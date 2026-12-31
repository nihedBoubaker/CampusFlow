package com.campusflow.attendance.dto;

import com.campusflow.attendance.entity.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record AttendanceRequest(
        @NotNull(message = "Student id is required")
        @Positive(message = "Student id must be positive")
        Long studentId,

        @NotNull(message = "Session id is required")
        @Positive(message = "Session id must be positive")
        Long sessionId,

        @NotNull(message = "Status is required")
        AttendanceStatus status,

        @Size(max = 500, message = "Note must not exceed 500 characters")
        String note
) {
}
