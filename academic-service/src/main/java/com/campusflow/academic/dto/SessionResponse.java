package com.campusflow.academic.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

public record SessionResponse(
        Long id,
        String title,
        Long subjectId,
        String subjectCode,
        String subjectName,
        Long groupId,
        String groupName,
        Long professorId,
        String room,
        LocalDate date,
        LocalTime startTime,
        LocalTime endTime,
        Instant createdAt,
        Instant updatedAt
) {
}
