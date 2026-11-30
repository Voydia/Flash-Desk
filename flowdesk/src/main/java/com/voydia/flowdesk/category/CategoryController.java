package com.voydia.flowdesk.category;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {
    private final CategoryService service;
    public CategoryController(CategoryService service) { this.service = service; }

    @GetMapping
    public List<TicketCategoryEntity> list() { return service.list(); }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public TicketCategoryEntity create(@Valid @RequestBody CategoryRequest request) {
        return service.create(request.name(), request.description());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public void deactivate(@PathVariable long id) { service.deactivate(id); }

    public record CategoryRequest(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description) { }
}
