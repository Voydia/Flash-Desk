package com.voydia.flowdesk.user;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {
    private final UserService service;
    public UserController(UserService service) { this.service = service; }
    @GetMapping public List<UserService.UserSummary> list() { return service.list(); }
    @PostMapping public UserService.UserSummary create(@Valid @RequestBody UserService.CreateUserRequest request) { return service.create(request); }
}
