package com.voydia.flowdesk.auth;

import com.voydia.flowdesk.user.UserRole;
import java.time.Instant;

public record AuthenticatedUser(Long id, String username, UserRole role, Long departmentId,
                                String tokenId, Instant tokenExpiresAt) {
}
