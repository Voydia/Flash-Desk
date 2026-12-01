package com.voydia.flowdesk.ticket;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TicketStatusTest {
    @Test
    void supportsExpectedLifecycleTransitions() {
        assertTrue(TicketStatus.NEW.canTransitionTo(TicketStatus.ASSIGNED));
        assertTrue(TicketStatus.ASSIGNED.canTransitionTo(TicketStatus.ACCEPTED));
        assertTrue(TicketStatus.ACCEPTED.canTransitionTo(TicketStatus.IN_PROGRESS));
        assertTrue(TicketStatus.IN_PROGRESS.canTransitionTo(TicketStatus.WAITING_FOR_REQUESTER));
        assertTrue(TicketStatus.IN_PROGRESS.canTransitionTo(TicketStatus.RESOLVED));
        assertTrue(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.CLOSED));
        assertTrue(TicketStatus.CLOSED.canTransitionTo(TicketStatus.IN_PROGRESS));
    }

    @Test
    void rejectsInvalidTransitions() {
        assertFalse(TicketStatus.NEW.canTransitionTo(TicketStatus.CLOSED));
        assertFalse(TicketStatus.CANCELLED.canTransitionTo(TicketStatus.IN_PROGRESS));
        assertFalse(TicketStatus.RESOLVED.canTransitionTo(TicketStatus.ASSIGNED));
        assertFalse(TicketStatus.CLOSED.canTransitionTo(TicketStatus.CANCELLED));
    }
}
