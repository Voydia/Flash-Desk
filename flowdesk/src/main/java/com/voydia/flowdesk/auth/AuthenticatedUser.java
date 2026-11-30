package com.voydia.flowdesk.auth;

import com.voydia.flowdesk.user.UserRole;

public record AuthenticatedUser(Long id, String username, UserRole role, Long departmentId) {
}
