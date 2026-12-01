package com.voydia.flowdesk.ticket;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.voydia.flowdesk.auth.AuthenticatedUser;
import com.voydia.flowdesk.auth.CurrentUser;
import com.voydia.flowdesk.category.TicketCategoryEntity;
import com.voydia.flowdesk.category.TicketCategoryMapper;
import com.voydia.flowdesk.common.ApiException;
import com.voydia.flowdesk.user.UserEntity;
import com.voydia.flowdesk.user.UserMapper;
import com.voydia.flowdesk.user.UserRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class TicketService {
    private final TicketMapper tickets;
    private final TicketHistoryMapper histories;
    private final TicketCategoryMapper categories;
    private final UserMapper users;

    public TicketService(TicketMapper tickets, TicketHistoryMapper histories,
                         TicketCategoryMapper categories, UserMapper users) {
        this.tickets = tickets;
        this.histories = histories;
        this.categories = categories;
        this.users = users;
    }

    @Transactional
    public TicketEntity create(TicketRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.EMPLOYEE);
        if (actor.departmentId() == null) throw ApiException.invalid("User must belong to a department to create a ticket");
        TicketCategoryEntity category = categories.selectById(request.categoryId());
        if (category == null || !Boolean.TRUE.equals(category.getActive())) throw ApiException.notFound("Active category not found");
        TicketEntity ticket = new TicketEntity();
        ticket.setTicketNo("FD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        ticket.setTitle(request.title());
        ticket.setDescription(request.description());
        ticket.setCategoryId(request.categoryId());
        ticket.setRequesterId(actor.id());
        ticket.setDepartmentId(actor.departmentId());
        ticket.setPriority(request.priority().name());
        ticket.setStatus(TicketStatus.NEW.name());
        ticket.setSlaDueAt(LocalDateTime.now().plus(request.priority().sla()));
        ticket.setSlaEscalated(false);
        ticket.setVersion(0L);
        tickets.insert(ticket);
        history(ticket, actor, "CREATED", null, TicketStatus.NEW, request.description());
        return ticket;
    }

    public Page<TicketEntity> list(long page, long size, TicketStatus status, TicketPriority priority) {
        AuthenticatedUser actor = CurrentUser.get();
        LambdaQueryWrapper<TicketEntity> query = new LambdaQueryWrapper<>();
        if (status != null) query.eq(TicketEntity::getStatus, status.name());
        if (priority != null) query.eq(TicketEntity::getPriority, priority.name());
        switch (actor.role()) {
            case EMPLOYEE -> query.eq(TicketEntity::getRequesterId, actor.id());
            case AGENT -> query.and(scope -> scope.eq(TicketEntity::getAssigneeId, actor.id())
                    .or(actor.departmentId() != null, available -> available.eq(TicketEntity::getDepartmentId, actor.departmentId())
                            .isNull(TicketEntity::getAssigneeId).eq(TicketEntity::getStatus, TicketStatus.NEW.name())));
            case SUPERVISOR -> query.eq(TicketEntity::getDepartmentId, actor.departmentId() == null ? -1L : actor.departmentId());
            case ADMIN -> { }
        }
        query.orderByDesc(TicketEntity::getCreatedAt);
        return tickets.selectPage(new Page<>(page, size), query);
    }

    public TicketEntity get(long id) {
        TicketEntity ticket = requireTicket(id);
        AuthenticatedUser actor = CurrentUser.get();
        requireScope(ticket, actor);
        if (actor.role() == UserRole.AGENT && !actor.id().equals(ticket.getAssigneeId())
                && !(actor.departmentId() != null && actor.departmentId().equals(ticket.getDepartmentId())
                && ticket.getAssigneeId() == null && TicketStatus.NEW.name().equals(ticket.getStatus()))) {
            throw ApiException.forbidden();
        }
        return ticket;
    }

    public List<TicketHistoryEntity> history(long id) {
        TicketEntity ticket = requireTicket(id);
        AuthenticatedUser actor = CurrentUser.get();
        requireScope(ticket, actor);
        if (actor.role() == UserRole.AGENT && !actor.id().equals(ticket.getAssigneeId())
                && !(actor.departmentId() != null && actor.departmentId().equals(ticket.getDepartmentId())
                && ticket.getAssigneeId() == null && TicketStatus.NEW.name().equals(ticket.getStatus()))) {
            throw ApiException.forbidden();
        }
        return histories.selectList(new LambdaQueryWrapper<TicketHistoryEntity>()
                .eq(TicketHistoryEntity::getTicketId, id).orderByAsc(TicketHistoryEntity::getId));
    }

    @Transactional
    public TicketEntity assign(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.SUPERVISOR, UserRole.ADMIN);
        TicketEntity ticket = requireTicket(id);
        requireDepartmentScope(ticket, actor);
        if (!List.of(TicketStatus.NEW.name(), TicketStatus.ASSIGNED.name()).contains(ticket.getStatus())) {
            throw ApiException.invalid("Only new or assigned tickets can be assigned");
        }
        UserEntity target = requireAgent(request.assigneeId(), ticket.getDepartmentId());
        update(ticket, request.version(), TicketStatus.ASSIGNED, "ASSIGNED", request.note(), target.getId());
        return requireTicket(id);
    }

    @Transactional public TicketEntity accept(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.AGENT);
        TicketEntity ticket = requireTicket(id);
        if (ticket.getAssigneeId() == null && ticket.getStatus().equals(TicketStatus.NEW.name())
                && actor.departmentId() != null && actor.departmentId().equals(ticket.getDepartmentId())) {
            claimAndAccept(ticket, request, actor);
            return requireTicket(id);
        }
        return transition(id, request, UserRole.AGENT, TicketStatus.ASSIGNED, TicketStatus.ACCEPTED, "ACCEPTED", true);
    }
    @Transactional public TicketEntity start(long id, TicketActionRequest request) {
        return transition(id, request, UserRole.AGENT, TicketStatus.ACCEPTED, TicketStatus.IN_PROGRESS, "STARTED", true);
    }
    @Transactional public TicketEntity requestInformation(long id, TicketActionRequest request) {
        return transition(id, request, UserRole.AGENT, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_REQUESTER, "INFORMATION_REQUESTED", true);
    }
    @Transactional public TicketEntity supplement(long id, TicketActionRequest request) {
        return transition(id, request, UserRole.EMPLOYEE, TicketStatus.WAITING_FOR_REQUESTER, TicketStatus.IN_PROGRESS, "SUPPLEMENTED", false);
    }
    @Transactional public TicketEntity resolve(long id, TicketActionRequest request) {
        return transition(id, request, UserRole.AGENT, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "RESOLVED", true);
    }
    @Transactional public TicketEntity close(long id, TicketActionRequest request) {
        TicketEntity changed = transition(id, request, UserRole.EMPLOYEE, TicketStatus.RESOLVED, TicketStatus.CLOSED, "CLOSED", false);
        return changed;
    }
    @Transactional public TicketEntity reopen(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.EMPLOYEE);
        TicketEntity ticket = requireTicket(id);
        if (!actor.id().equals(ticket.getRequesterId())) throw ApiException.forbidden();
        requireVersion(ticket, request.version());
        TicketStatus from = TicketStatus.valueOf(ticket.getStatus());
        if (from != TicketStatus.RESOLVED && from != TicketStatus.CLOSED) {
            throw ApiException.invalid("Only resolved or closed tickets can be reopened");
        }
        update(ticket, request.version(), TicketStatus.IN_PROGRESS, "REOPENED", request.note(), null);
        return requireTicket(id);
    }
    @Transactional public TicketEntity cancel(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.EMPLOYEE, UserRole.ADMIN);
        TicketEntity ticket = requireTicket(id);
        if (actor.role() != UserRole.ADMIN && !ticket.getRequesterId().equals(actor.id())) throw ApiException.forbidden();
        requireVersion(ticket, request.version());
        TicketStatus from = TicketStatus.valueOf(ticket.getStatus());
        if (from == TicketStatus.RESOLVED || from == TicketStatus.CLOSED || from == TicketStatus.CANCELLED) {
            throw ApiException.invalid("Resolved or terminal tickets cannot be cancelled");
        }
        if (!from.canTransitionTo(TicketStatus.CANCELLED)) throw ApiException.invalid("Ticket cannot be cancelled from " + from);
        update(ticket, request.version(), TicketStatus.CANCELLED, "CANCELLED", request.note(), null);
        return requireTicket(id);
    }

    @Transactional
    public TicketEntity transfer(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.SUPERVISOR, UserRole.ADMIN);
        TicketEntity ticket = requireTicket(id);
        requireDepartmentScope(ticket, actor);
        TicketStatus status = TicketStatus.valueOf(ticket.getStatus());
        if (!List.of(TicketStatus.ASSIGNED, TicketStatus.ACCEPTED, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_REQUESTER).contains(status)) {
            throw ApiException.invalid("Ticket cannot be transferred from " + status);
        }
        if (!status.canTransitionTo(TicketStatus.ASSIGNED)) throw ApiException.invalid("Illegal transfer transition");
        UserEntity target = requireAgent(request.assigneeId(), ticket.getDepartmentId());
        update(ticket, request.version(), TicketStatus.ASSIGNED, "TRANSFERRED", request.note(), target.getId());
        return requireTicket(id);
    }

    @Transactional
    public TicketEntity escalate(long id, TicketActionRequest request) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, UserRole.SUPERVISOR, UserRole.ADMIN);
        TicketEntity ticket = requireTicket(id);
        requireDepartmentScope(ticket, actor);
        requireVersion(ticket, request.version());
        TicketPriority current = TicketPriority.valueOf(ticket.getPriority());
        TicketPriority next = switch (current) { case LOW -> TicketPriority.MEDIUM; case MEDIUM -> TicketPriority.HIGH; case HIGH, CRITICAL -> TicketPriority.CRITICAL; };
        if (next == current) throw ApiException.invalid("Ticket is already at the highest priority");
        int changed = tickets.update(null, new LambdaUpdateWrapper<TicketEntity>()
                .eq(TicketEntity::getId, id).eq(TicketEntity::getVersion, request.version())
                .eq(TicketEntity::getStatus, ticket.getStatus())
                .set(TicketEntity::getPriority, next.name()).set(TicketEntity::getVersion, request.version() + 1));
        if (changed == 0) throw ApiException.conflict("Ticket was changed by another user; reload and retry");
        history(ticket, actor, "ESCALATED", TicketStatus.valueOf(ticket.getStatus()), TicketStatus.valueOf(ticket.getStatus()), request.note());
        return requireTicket(id);
    }

    @Transactional
    protected TicketEntity transition(long id, TicketActionRequest request, UserRole role, TicketStatus from,
                                      TicketStatus to, String action, boolean mustBeAssignee) {
        AuthenticatedUser actor = CurrentUser.get();
        requireRole(actor, role);
        TicketEntity ticket = requireTicket(id);
        if (mustBeAssignee) {
            if (!actor.id().equals(ticket.getAssigneeId())) throw ApiException.forbidden();
        } else if (role == UserRole.EMPLOYEE && !actor.id().equals(ticket.getRequesterId())) {
            throw ApiException.forbidden();
        }
        requireVersion(ticket, request.version());
        if (!ticket.getStatus().equals(from.name()) || !from.canTransitionTo(to)) {
            throw ApiException.invalid("Ticket cannot transition from " + ticket.getStatus() + " to " + to);
        }
        update(ticket, request.version(), to, action, request.note(), null);
        return requireTicket(id);
    }

    private void update(TicketEntity ticket, long version, TicketStatus to, String action, String note, Long assigneeId) {
        AuthenticatedUser actor = CurrentUser.get();
        requireVersion(ticket, version);
        TicketStatus from = TicketStatus.valueOf(ticket.getStatus());
        if (from != to && !from.canTransitionTo(to)) throw ApiException.invalid("Ticket cannot transition from " + from + " to " + to);
        LambdaUpdateWrapper<TicketEntity> update = new LambdaUpdateWrapper<TicketEntity>()
                .eq(TicketEntity::getId, ticket.getId()).eq(TicketEntity::getVersion, version)
                .eq(TicketEntity::getStatus, from.name()).set(TicketEntity::getStatus, to.name())
                .set(TicketEntity::getVersion, version + 1);
        if (assigneeId != null) update.set(TicketEntity::getAssigneeId, assigneeId);
        if (to == TicketStatus.RESOLVED) update.set(TicketEntity::getResolvedAt, LocalDateTime.now());
        if (to == TicketStatus.CLOSED) update.set(TicketEntity::getClosedAt, LocalDateTime.now());
        if (to == TicketStatus.IN_PROGRESS && from == TicketStatus.CLOSED) update.set(TicketEntity::getClosedAt, null);
        int changed = tickets.update(null, update);
        if (changed == 0) throw ApiException.conflict("Ticket was changed by another user; reload and retry");
        history(ticket, actor, action, from, to, note);
    }

    private void history(TicketEntity ticket, AuthenticatedUser actor, String action, TicketStatus from, TicketStatus to, String note) {
        TicketHistoryEntity history = new TicketHistoryEntity();
        history.setTicketId(ticket.getId()); history.setActorId(actor.id()); history.setAction(action);
        history.setFromStatus(from == null ? null : from.name()); history.setToStatus(to == null ? null : to.name());
        history.setNote(note);
        histories.insert(history);
    }

    private void claimAndAccept(TicketEntity ticket, TicketActionRequest request, AuthenticatedUser actor) {
        requireVersion(ticket, request.version());
        int changed = tickets.update(null, new LambdaUpdateWrapper<TicketEntity>()
                .eq(TicketEntity::getId, ticket.getId()).eq(TicketEntity::getVersion, request.version())
                .eq(TicketEntity::getDepartmentId, actor.departmentId()).isNull(TicketEntity::getAssigneeId)
                .eq(TicketEntity::getStatus, TicketStatus.NEW.name())
                .set(TicketEntity::getAssigneeId, actor.id()).set(TicketEntity::getStatus, TicketStatus.ACCEPTED.name())
                .set(TicketEntity::getVersion, request.version() + 1));
        if (changed == 0) throw ApiException.conflict("Ticket was claimed by another agent; reload and retry");
        history(ticket, actor, "CLAIMED_AND_ACCEPTED", TicketStatus.NEW, TicketStatus.ACCEPTED, request.note());
    }

    private TicketEntity requireTicket(long id) {
        TicketEntity ticket = tickets.selectById(id);
        if (ticket == null) throw ApiException.notFound("Ticket not found");
        return ticket;
    }

    private void requireScope(TicketEntity ticket, AuthenticatedUser actor) {
        switch (actor.role()) {
            case ADMIN -> { }
            case EMPLOYEE -> { if (!ticket.getRequesterId().equals(actor.id())) throw ApiException.forbidden(); }
            case AGENT -> {
                boolean assignedToActor = actor.id().equals(ticket.getAssigneeId());
                boolean availableInDepartment = actor.departmentId() != null
                        && actor.departmentId().equals(ticket.getDepartmentId())
                        && ticket.getAssigneeId() == null && TicketStatus.NEW.name().equals(ticket.getStatus());
                if (!assignedToActor && !availableInDepartment) throw ApiException.forbidden();
            }
            case SUPERVISOR -> requireDepartmentScope(ticket, actor);
        }
    }

    private void requireDepartmentScope(TicketEntity ticket, AuthenticatedUser actor) {
        if (actor.role() != UserRole.ADMIN && !ticket.getDepartmentId().equals(actor.departmentId())) throw ApiException.forbidden();
    }

    private UserEntity requireAgent(Long userId, Long departmentId) {
        if (userId == null) throw ApiException.invalid("Assignee is required");
        UserEntity user = users.selectById(userId);
        if (user == null || !UserRole.AGENT.name().equals(user.getRole()) || !departmentId.equals(user.getDepartmentId()) || !Boolean.TRUE.equals(user.getEnabled())) {
            throw ApiException.invalid("Assignee must be an enabled agent in the ticket department");
        }
        return user;
    }

    private void requireVersion(TicketEntity ticket, long version) {
        if (!ticket.getVersion().equals(version)) throw ApiException.conflict("Ticket version is stale; reload and retry");
    }

    private void requireRole(AuthenticatedUser actor, UserRole... allowed) {
        for (UserRole role : allowed) if (actor.role() == role) return;
        throw ApiException.forbidden();
    }
}
