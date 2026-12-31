package com.campusflow.common.security;

import com.campusflow.common.exception.UnauthorizedException;
import com.campusflow.common.jwt.AuthenticatedUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    // Retourne l'utilisateur extrait du JWT par JwtAuthenticationFilter, ou lève 401 si le contexte est vide.
    // Point d'entrée des contrôles de propriété (étudiant, professeur) dans les services métier.
    public static AuthenticatedUser getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new UnauthorizedException("Authentication required");
        }
        return user;
    }
}
