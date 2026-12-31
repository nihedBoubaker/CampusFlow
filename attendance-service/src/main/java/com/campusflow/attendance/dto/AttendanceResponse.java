package com.campusflow.attendance.dto;

import com.campusflow.attendance.entity.AttendanceStatus;

import java.time.Instant;
import java.time.LocalDate;

public record AttendanceResponse(
        Long id,
        Long studentId,
        Long sessionId,
        Long subjectId,
        Long groupId,
        LocalDate sessionDate,
        AttendanceStatus status,
        String note,
        Long recordedBy,
        Long justificationId,
        Instant createdAt,
        Instant updatedAt
) {
}
