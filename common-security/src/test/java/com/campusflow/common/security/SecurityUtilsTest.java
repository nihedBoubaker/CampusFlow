package com.campusflow.common.security;

import com.campusflow.common.exception.UnauthorizedException;
import com.campusflow.common.jwt.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecurityUtilsTest {

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void throwsUnauthorizedWhenNoAuthenticationIsPresent() {
        SecurityContextHolder.clearContext();
        assertThrows(UnauthorizedException.class, SecurityUtils::getCurrentUser);
    }

    @Test
    void throwsUnauthorizedWhenPrincipalIsNotAnAuthenticatedUser() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("anonymous", null, List.of()));
        assertThrows(UnauthorizedException.class, SecurityUtils::getCurrentUser);
    }

    @Test
    void returnsCurrentAuthenticatedUser() {
        AuthenticatedUser user = new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        assertSame(user, SecurityUtils.getCurrentUser());
        assertEquals("alice.dupont@campusflow.com", SecurityUtils.getCurrentUser().email());
    }
}
