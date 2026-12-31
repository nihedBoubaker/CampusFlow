package com.campusflow.auth.dto;

import com.campusflow.auth.entity.Role;

import java.time.Instant;

public record UserResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        Role role,
        Long studentId,
        Long professorId,
        boolean enabled,
        Instant createdAt,
        Instant updatedAt
) {
}
