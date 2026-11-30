package com.voydia.flowdesk.ticket;

import java.time.Duration;

public enum TicketPriority {
    LOW(Duration.ofHours(72)), MEDIUM(Duration.ofHours(24)), HIGH(Duration.ofHours(8)), CRITICAL(Duration.ofHours(4));

    private final Duration sla;
    TicketPriority(Duration sla) { this.sla = sla; }
    public Duration sla() { return sla; }
}
