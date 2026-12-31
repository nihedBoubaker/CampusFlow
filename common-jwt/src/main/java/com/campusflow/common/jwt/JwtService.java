package com.campusflow.common.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * Generates and validates the custom HMAC-SHA JWT (HS512 with the 72-byte
 * shared secret, jjwt selects the strongest algorithm the key supports) used
 * by every CampusFlow service. Besides the subject (email), the token carries the user id (uid),
 * the role and, for STUDENT / PROFESSOR accounts, the business profile id
 * (sid / pid) used by ownership checks. Every service verifies the signature
 * locally with the shared secret, without calling auth-service.
 */
@Component
public class JwtService {

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(JwtProperties properties) {
        String secret = properties.getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("campusflow.security.jwt.secret must be at least 32 bytes long");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = properties.getExpirationMs();
    }

    public String generateToken(AuthenticatedUser user) {
        Date now = new Date();
        JwtBuilder builder = Jwts.builder()
                .subject(user.email())
                .claim("uid", user.userId())
                .claim("role", user.role())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMs))
                .signWith(key);
        if (user.studentId() != null) {
            builder.claim("sid", user.studentId());
        }
        if (user.professorId() != null) {
            builder.claim("pid", user.professorId());
        }
        return builder.compact();
    }

    public AuthenticatedUser parseToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return new AuthenticatedUser(
                toLong(claims.get("uid")),
                claims.getSubject(),
                claims.get("role", String.class),
                toLong(claims.get("sid")),
                toLong(claims.get("pid"))
        );
    }

    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(value.toString());
    }
}
