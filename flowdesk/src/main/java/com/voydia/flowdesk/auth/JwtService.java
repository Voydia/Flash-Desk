package com.voydia.flowdesk.auth;

import com.voydia.flowdesk.user.UserEntity;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final Duration expiration;

    public JwtService(@Value("${flowdesk.jwt.secret}") String secret,
                      @Value("${flowdesk.jwt.expiration:PT8H}") Duration expiration) {
        try {
            this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("JWT_SECRET must be a Base64-encoded key of at least 32 bytes", ex);
        }
        this.expiration = expiration;
    }

    public String issue(UserEntity user) {
        Instant now = Instant.now();
        return Jwts.builder().id(UUID.randomUUID().toString()).subject(user.getUsername()).claim("uid", user.getId())
                .claim("role", user.getRole()).claim("departmentId", user.getDepartmentId())
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(expiration)))
                .signWith(key).compact();
    }

    public AuthenticatedUser parse(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        if (claims.getId() == null || claims.getId().isBlank()) {
            throw new IllegalArgumentException("JWT is missing jti");
        }
        Number department = claims.get("departmentId", Number.class);
        return new AuthenticatedUser(claims.get("uid", Number.class).longValue(), claims.getSubject(),
                com.voydia.flowdesk.user.UserRole.valueOf(claims.get("role", String.class)),
                department == null ? null : department.longValue(), claims.getId(),
                claims.getExpiration().toInstant());
    }

    public TokenDetails tokenDetails(String token) {
        Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        return tokenDetails(claims);
    }

    private TokenDetails tokenDetails(Claims claims) {
        return new TokenDetails(claims.getId(), claims.getExpiration().toInstant());
    }

    public record TokenDetails(String jti, Instant expiresAt) { }
}
