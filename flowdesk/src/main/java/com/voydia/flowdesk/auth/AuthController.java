package com.voydia.flowdesk.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.voydia.flowdesk.common.ApiException;
import com.voydia.flowdesk.user.UserEntity;
import com.voydia.flowdesk.user.UserMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenBlacklistService blacklist;

    public AuthController(UserMapper userMapper, PasswordEncoder passwordEncoder, JwtService jwtService,
                          TokenBlacklistService blacklist) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.blacklist = blacklist;
    }

    @PostMapping("/logout")
    public void logout(@AuthenticationPrincipal AuthenticatedUser user) {
        try {
            blacklist.revoke(user.tokenId(), user.tokenExpiresAt());
        } catch (org.springframework.dao.DataAccessException ex) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AUTHENTICATION_UNAVAILABLE", "Authentication service is temporarily unavailable");
        }
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        UserEntity user = userMapper.selectOne(Wrappers.<UserEntity>lambdaQuery().eq(UserEntity::getUsername, request.username()));
        if (user == null || !Boolean.TRUE.equals(user.getEnabled()) || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Username or password is incorrect");
        }
        return new LoginResponse(jwtService.issue(user), "Bearer", user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) { }
    public record LoginResponse(String accessToken, String tokenType, Long userId, String username, String displayName, String role) { }
}
