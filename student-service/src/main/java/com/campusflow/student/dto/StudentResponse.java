package com.campusflow.student.dto;

import java.time.Instant;
import java.time.LocalDate;

public record StudentResponse(
        Long id,
        String studentNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        LocalDate dateOfBirth,
        Long groupId,
        Instant createdAt,
        Instant updatedAt
) {
}
