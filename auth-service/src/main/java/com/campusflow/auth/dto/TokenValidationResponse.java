package com.campusflow.auth.dto;

public record TokenValidationResponse(
        boolean valid,
        Long userId,
        String email,
        String role,
        Long studentId,
        Long professorId
) {
}
