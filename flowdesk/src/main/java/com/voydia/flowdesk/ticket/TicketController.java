package com.voydia.flowdesk.ticket;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {
    private final TicketService service;
    @Value("${flowdesk.pagination.max-size:100}") private long maxPageSize;

    public TicketController(TicketService service) { this.service = service; }

    @PostMapping public TicketEntity create(@Valid @RequestBody TicketRequest request) { return service.create(request); }

    @GetMapping public TicketPage list(@RequestParam(defaultValue = "1") @Min(1) long page,
                                       @RequestParam(defaultValue = "20") @Min(1) @Max(100) long size,
                                       @RequestParam(required = false) TicketStatus status,
                                       @RequestParam(required = false) TicketPriority priority) {
        var result = service.list(page, Math.min(size, maxPageSize), status, priority);
        return new TicketPage(result.getRecords(), result.getTotal(), result.getCurrent(), result.getSize());
    }

    @GetMapping("/{id}") public TicketEntity get(@PathVariable long id) { return service.get(id); }
    @GetMapping("/{id}/history") public List<TicketHistoryEntity> history(@PathVariable long id) { return service.history(id); }
    @PostMapping("/{id}/assign") public TicketEntity assign(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.assign(id, body); }
    @PostMapping("/{id}/accept") public TicketEntity accept(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.accept(id, body); }
    @PostMapping("/{id}/start") public TicketEntity start(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.start(id, body); }
    @PostMapping("/{id}/request-information") public TicketEntity requestInformation(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.requestInformation(id, body); }
    @PostMapping("/{id}/supplement") public TicketEntity supplement(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.supplement(id, body); }
    @PostMapping("/{id}/resolve") public TicketEntity resolve(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.resolve(id, body); }
    @PostMapping("/{id}/close") public TicketEntity close(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.close(id, body); }
    @PostMapping("/{id}/reopen") public TicketEntity reopen(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.reopen(id, body); }
    @PostMapping("/{id}/cancel") public TicketEntity cancel(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.cancel(id, body); }
    @PostMapping("/{id}/transfer") public TicketEntity transfer(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.transfer(id, body); }
    @PostMapping("/{id}/escalate") public TicketEntity escalate(@PathVariable long id, @Valid @RequestBody TicketActionRequest body) { return service.escalate(id, body); }

    public record TicketPage(List<TicketEntity> records, long total, long page, long size) { }
}
