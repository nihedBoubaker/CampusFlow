package com.campusflow.common.jwt;

import java.io.Serializable;

public record AuthenticatedUser(Long userId, String email, String role, Long studentId, Long professorId) implements Serializable {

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
