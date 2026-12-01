package com.voydia.flowdesk.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voydia.flowdesk.common.ApiError;
import com.voydia.flowdesk.user.UserEntity;
import com.voydia.flowdesk.user.UserMapper;
import com.voydia.flowdesk.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final UserMapper users;
    private final TokenBlacklistService blacklist;

    public JwtAuthenticationFilter(JwtService jwtService, ObjectMapper objectMapper, UserMapper users,
                                   TokenBlacklistService blacklist) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.users = users;
        this.blacklist = blacklist;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            try {
                String token = header.substring(7);
                AuthenticatedUser tokenUser = jwtService.parse(token);
                if (blacklist.isRevoked(tokenUser.tokenId())) {
                    writeUnauthorized(response, request, "TOKEN_REVOKED", "Token has been logged out");
                    return;
                }
                UserEntity current = users.selectOne(Wrappers.<UserEntity>lambdaQuery()
                        .eq(UserEntity::getUsername, tokenUser.username()));
                if (current == null || !Boolean.TRUE.equals(current.getEnabled())) {
                    writeUnauthorized(response, request, "INVALID_TOKEN", "User is disabled or no longer exists");
                    return;
                }
                AuthenticatedUser user = new AuthenticatedUser(current.getId(), current.getUsername(),
                        UserRole.valueOf(current.getRole()), current.getDepartmentId(),
                        tokenUser.tokenId(), tokenUser.tokenExpiresAt());
                var auth = new UsernamePasswordAuthenticationToken(user, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | IllegalArgumentException ex) {
                writeUnauthorized(response, request, "INVALID_TOKEN", "Bearer token is invalid or expired");
                return;
            } catch (DataAccessException ex) {
                log.error("Redis unavailable while checking JWT revocation; rejecting request");
                writeError(response, request, HttpStatus.SERVICE_UNAVAILABLE.value(),
                        "AUTHENTICATION_UNAVAILABLE", "Authentication service is temporarily unavailable");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response, HttpServletRequest request,
                                   String code, String message) throws IOException {
        writeError(response, request, HttpStatus.UNAUTHORIZED.value(), code, message);
    }

    private void writeError(HttpServletResponse response, HttpServletRequest request,
                            int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), new ApiError(Instant.now(), status,
                code, message, request.getRequestURI()));
    }
}
