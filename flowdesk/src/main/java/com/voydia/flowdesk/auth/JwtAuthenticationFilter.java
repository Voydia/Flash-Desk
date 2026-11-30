package com.voydia.flowdesk.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voydia.flowdesk.common.ApiError;
import com.voydia.flowdesk.user.UserEntity;
import com.voydia.flowdesk.user.UserMapper;
import com.voydia.flowdesk.user.UserRole;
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
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final UserMapper users;

    public JwtAuthenticationFilter(JwtService jwtService, ObjectMapper objectMapper, UserMapper users) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            try {
                AuthenticatedUser tokenUser = jwtService.parse(header.substring(7));
                UserEntity current = users.selectOne(Wrappers.<UserEntity>lambdaQuery()
                        .eq(UserEntity::getUsername, tokenUser.username()));
                if (current == null || !Boolean.TRUE.equals(current.getEnabled())) {
                    writeUnauthorized(response, request, "INVALID_TOKEN", "User is disabled or no longer exists");
                    return;
                }
                AuthenticatedUser user = new AuthenticatedUser(current.getId(), current.getUsername(),
                        UserRole.valueOf(current.getRole()), current.getDepartmentId());
                var auth = new UsernamePasswordAuthenticationToken(user, null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | IllegalArgumentException ex) {
                writeUnauthorized(response, request, "INVALID_TOKEN", "Bearer token is invalid or expired");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private void writeUnauthorized(HttpServletResponse response, HttpServletRequest request,
                                   String code, String message) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), new ApiError(Instant.now(), 401,
                code, message, request.getRequestURI()));
    }
}
