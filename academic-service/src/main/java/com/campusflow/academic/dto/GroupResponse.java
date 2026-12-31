package com.campusflow.academic.dto;

import java.time.Instant;

public record GroupResponse(
        Long id,
        String name,
        Integer capacity,
        Long classId,
        String className,
        String classLevel,
        Long departmentId,
        Instant createdAt,
        Instant updatedAt
) {
}
