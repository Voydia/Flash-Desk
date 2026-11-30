package com.voydia.flowdesk.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TicketRequest(@NotBlank @Size(max = 200) String title,
                            @NotBlank String description,
                            @NotNull Long categoryId,
                            @NotNull TicketPriority priority) { }
