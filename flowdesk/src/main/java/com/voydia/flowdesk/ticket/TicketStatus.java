package com.voydia.flowdesk.ticket;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public enum TicketStatus {
    NEW,
    ASSIGNED,
    ACCEPTED,
    IN_PROGRESS,
    WAITING_FOR_REQUESTER,
    RESOLVED,
    CLOSED,
    CANCELLED;

    private static final Map<TicketStatus, Set<TicketStatus>> TRANSITIONS = Map.of(
            NEW, EnumSet.of(ASSIGNED, ACCEPTED, CANCELLED),
            ASSIGNED, EnumSet.of(ACCEPTED, CANCELLED),
            ACCEPTED, EnumSet.of(IN_PROGRESS, ASSIGNED, CANCELLED),
            IN_PROGRESS, EnumSet.of(WAITING_FOR_REQUESTER, RESOLVED, ASSIGNED, CANCELLED),
            WAITING_FOR_REQUESTER, EnumSet.of(IN_PROGRESS, ASSIGNED, CANCELLED),
            RESOLVED, EnumSet.of(CLOSED, IN_PROGRESS),
            CLOSED, EnumSet.of(IN_PROGRESS),
            CANCELLED, EnumSet.noneOf(TicketStatus.class)
    );

    public boolean canTransitionTo(TicketStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }
}
