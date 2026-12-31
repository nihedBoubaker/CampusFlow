package com.campusflow.academic.dto;

import java.time.Instant;

public record ClassResponse(
        Long id,
        String name,
        String level,
        Long departmentId,
        String departmentName,
        Instant createdAt,
        Instant updatedAt
) {
}
