package com.campusflow.common.jwt;

import java.io.Serializable;

// Identité issue du JWT, partagée par tous les services (studentId/professorId sont null si le compte n'est pas rattaché).
public record AuthenticatedUser(Long userId, String email, String role, Long studentId, Long professorId) implements Serializable {

    // Comparaison insensible à la casse avec le rôle porté par le jeton (ADMIN, PROFESSOR, STUDENT).
    public boolean hasRole(String expected) {
        return expected != null && expected.equalsIgnoreCase(role);
    }

    public boolean isAdmin() {
        return hasRole("ADMIN");
    }

    public boolean isProfessor() {
        return hasRole("PROFESSOR");
    }

    public boolean isStudent() {
        return hasRole("STUDENT");
    }
}
