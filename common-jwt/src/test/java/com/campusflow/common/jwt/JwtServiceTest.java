package com.campusflow.common.jwt;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTest {

    private static final String SECRET = "CampusFlowTestOnlyJwtSecretKey-2026-DoNotUseInProduction-AtLeast64CharactersLong!!";
    private static final String OTHER_SECRET = "AnotherCampusFlowSecretKey-2026-ForWrongKeyTests-AtLeast64CharactersLong!!";

    private JwtService service(String secret, long expirationMs) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setExpirationMs(expirationMs);
        return new JwtService(properties);
    }

    private JwtService defaultService() {
        return service(SECRET, 86_400_000L);
    }

    @Test
    void generateAndParseTokenRoundTripsStudentClaims() {
        JwtService jwtService = defaultService();
        AuthenticatedUser user = new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null);

        String token = jwtService.generateToken(user);
        AuthenticatedUser parsed = jwtService.parseToken(token);

        assertNotNull(token);
        assertEquals(4L, parsed.userId());
        assertEquals("alice.dupont@campusflow.com", parsed.email());
        assertEquals("STUDENT", parsed.role());
        assertEquals(1L, parsed.studentId());
        assertNull(parsed.professorId());
        assertTrue(parsed.isStudent());
        assertFalse(parsed.isAdmin());
    }

    @Test
    void generateAndParseTokenRoundTripsProfessorAndAdminClaims() {
        JwtService jwtService = defaultService();

        String professorToken = jwtService.generateToken(
                new AuthenticatedUser(2L, "sophie.martin@campusflow.com", "PROFESSOR", null, 1L));
        AuthenticatedUser professor = jwtService.parseToken(professorToken);
        assertEquals(2L, professor.userId());
        assertEquals("PROFESSOR", professor.role());
        assertNull(professor.studentId());
        assertEquals(1L, professor.professorId());
        assertTrue(professor.isProfessor());

        String adminToken = jwtService.generateToken(
                new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
        AuthenticatedUser admin = jwtService.parseToken(adminToken);
        assertEquals(1L, admin.userId());
        assertEquals("ADMIN", admin.role());
        assertNull(admin.studentId());
        assertNull(admin.professorId());
        assertTrue(admin.isAdmin());
    }

    @Test
    void validateTokenReturnsTrueForFreshToken() {
        JwtService jwtService = defaultService();
        String token = jwtService.generateToken(
                new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
        assertTrue(jwtService.validateToken(token));
    }

    @Test
    void validateTokenReturnsFalseForGarbageAndTamperedTokens() {
        JwtService jwtService = defaultService();
        String token = jwtService.generateToken(
                new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

        assertFalse(jwtService.validateToken("not-a-jwt"));
        assertFalse(jwtService.validateToken(""));
        assertFalse(jwtService.validateToken(token + "tampered"));
        assertThrows(JwtException.class, () -> jwtService.parseToken("not-a-jwt"));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtService issuer = defaultService();
        JwtService verifier = service(OTHER_SECRET, 86_400_000L);
        String token = issuer.generateToken(
                new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

        assertFalse(verifier.validateToken(token));
        assertThrows(JwtException.class, () -> verifier.parseToken(token));
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService jwtService = service(SECRET, -1_000L);
        String token = jwtService.generateToken(
                new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));

        assertFalse(jwtService.validateToken(token));
        assertThrows(JwtException.class, () -> jwtService.parseToken(token));
    }

    @Test
    void shortSecretIsRejectedAtConstruction() {
        JwtProperties properties = new JwtProperties();
        properties.setSecret("too-short");
        assertThrows(IllegalStateException.class, () -> new JwtService(properties));

        JwtProperties nullSecret = new JwtProperties();
        nullSecret.setSecret(null);
        assertThrows(IllegalStateException.class, () -> new JwtService(nullSecret));
    }

    @Test
    void expirationMsIsExposed() {
        assertEquals(86_400_000L, defaultService().getExpirationMs());
    }
}
