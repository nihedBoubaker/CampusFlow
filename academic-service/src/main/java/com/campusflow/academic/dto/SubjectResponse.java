package com.campusflow.academic.dto;

import java.time.Instant;
import java.util.Set;

public record SubjectResponse(
        Long id,
        String code,
        String name,
        String description,
        Integer credits,
        Long departmentId,
        String departmentName,
        Set<Long> professorIds,
        Instant createdAt,
        Instant updatedAt
) {
}
