package com.voydia.flowdesk.ticket;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class SlaService {
    private final TicketMapper tickets;
    private final SlaEventMapper events;
    private final TicketHistoryMapper histories;

    public SlaService(TicketMapper tickets, SlaEventMapper events, TicketHistoryMapper histories) {
        this.tickets = tickets; this.events = events; this.histories = histories;
    }

    @Scheduled(fixedDelayString = "${flowdesk.sla.scan-interval:PT1M}")
    @Transactional
    public void scanOverdueTickets() {
        List<TicketEntity> overdue = tickets.selectList(Wrappers.<TicketEntity>lambdaQuery()
                .eq(TicketEntity::getSlaEscalated, false)
                .lt(TicketEntity::getSlaDueAt, LocalDateTime.now())
                .notIn(TicketEntity::getStatus, TicketStatus.RESOLVED.name(), TicketStatus.CLOSED.name(), TicketStatus.CANCELLED.name()));
        for (TicketEntity ticket : overdue) recordOverdue(ticket);
    }

    private void recordOverdue(TicketEntity ticket) {
        int updated = tickets.update(null, new LambdaUpdateWrapper<TicketEntity>()
                .eq(TicketEntity::getId, ticket.getId()).eq(TicketEntity::getVersion, ticket.getVersion())
                .eq(TicketEntity::getStatus, ticket.getStatus())
                .eq(TicketEntity::getSlaEscalated, false).lt(TicketEntity::getSlaDueAt, LocalDateTime.now())
                .set(TicketEntity::getSlaEscalated, true)
                .set(TicketEntity::getPriority, TicketPriority.CRITICAL.name())
                .set(TicketEntity::getVersion, ticket.getVersion() + 1));
        if (updated == 0) return;
        SlaEventEntity event = new SlaEventEntity();
        event.setTicketId(ticket.getId());
        event.setEventKey("INITIAL_OVERDUE");
        event.setEventType("ESCALATED");
        event.setDetails("SLA deadline passed at " + ticket.getSlaDueAt());
        events.insert(event);
        TicketHistoryEntity history = new TicketHistoryEntity();
        history.setTicketId(ticket.getId());
        history.setAction("SLA_ESCALATED");
        history.setFromStatus(ticket.getStatus());
        history.setToStatus(ticket.getStatus());
        history.setNote("Priority changed from " + ticket.getPriority() + " to CRITICAL");
        histories.insert(history);
    }
}
