package com.campusflow.auth.dto;

import com.campusflow.auth.entity.Role;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresIn,
        Long userId,
        String email,
        Role role,
        String firstName,
        String lastName,
        Long studentId,
        Long professorId
) {
}
