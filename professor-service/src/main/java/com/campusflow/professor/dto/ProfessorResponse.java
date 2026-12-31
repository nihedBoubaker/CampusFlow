package com.campusflow.professor.dto;

import java.time.Instant;
import java.util.Set;

public record ProfessorResponse(
        Long id,
        String employeeNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        Long departmentId,
        Set<Long> subjectIds,
        Instant createdAt,
        Instant updatedAt
) {
}
