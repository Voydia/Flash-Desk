package com.voydia.flowdesk.user;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.voydia.flowdesk.common.ApiException;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserService {
    private final UserMapper users;
    private final DepartmentMapper departments;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserMapper users, DepartmentMapper departments, PasswordEncoder passwordEncoder) {
        this.users = users; this.departments = departments; this.passwordEncoder = passwordEncoder;
    }

    public List<UserSummary> list() {
        return users.selectList(Wrappers.<UserEntity>lambdaQuery().orderByAsc(UserEntity::getUsername)).stream()
                .map(u -> new UserSummary(u.getId(), u.getUsername(), u.getDisplayName(), u.getEmail(), u.getRole(), u.getDepartmentId(), u.getEnabled())).toList();
    }

    @Transactional
    public UserSummary create(CreateUserRequest request) {
        if (users.selectCount(Wrappers.<UserEntity>lambdaQuery().eq(UserEntity::getUsername, request.username())) > 0) {
            throw ApiException.conflict("Username already exists");
        }
        if (departments.selectById(request.departmentId()) == null) throw ApiException.invalid("Department does not exist");
        UserEntity user = new UserEntity();
        user.setUsername(request.username()); user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName()); user.setEmail(request.email());
        user.setRole(request.role().name()); user.setDepartmentId(request.departmentId()); user.setEnabled(true);
        users.insert(user);
        return new UserSummary(user.getId(), user.getUsername(), user.getDisplayName(), user.getEmail(), user.getRole(), user.getDepartmentId(), user.getEnabled());
    }

    public record CreateUserRequest(@NotBlank @Size(max = 64) String username,
                                    @NotBlank @Size(min = 12, max = 72) String password,
                                    @NotBlank @Size(max = 100) String displayName,
                                    @NotBlank @Email @Size(max = 160) String email,
                                    @NotNull UserRole role, @NotNull Long departmentId) { }
    public record UserSummary(Long id, String username, String displayName, String email, String role,
                              Long departmentId, Boolean enabled) { }
}
