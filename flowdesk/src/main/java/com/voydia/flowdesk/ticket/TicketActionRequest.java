package com.voydia.flowdesk.ticket;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TicketActionRequest(@NotNull Long version, @Size(max = 2000) String note,
                                  Long assigneeId) { }
