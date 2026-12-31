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

    // Récupère le secret partagé et la durée de validité depuis campusflow.security.jwt, puis construit la clé HMAC.
    // La vérification de taille (>= 32 octets) échoue au démarrage si le secret est trop faible.
    public JwtService(JwtProperties properties) {
        String secret = properties.getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("campusflow.security.jwt.secret must be at least 32 bytes long");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = properties.getExpirationMs();
    }

    // Construit le JWT signé : email en sujet (sub), puis uid, role et éventuellement sid (étudiant) ou pid (professeur).
    // Les claims sid/pid sont relus par les contrôles de propriété des services métier.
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

    // Vérifie la signature et la date d'expiration, puis reconstruit l'utilisateur authentifié à partir des claims.
    // Une JwtException est levée si le jeton est malformé, expiré ou signé avec une autre clé.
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

    // Variante booléenne utilisée par /api/auth/validate : aucune exception n'est propagée.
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

    // jjwt peut désérialiser les identifiants numériques en Integer ou en String selon leur taille.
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
