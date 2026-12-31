package com.campusflow.attendance.dto;

import com.campusflow.attendance.entity.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AttendanceUpdateRequest(
        @NotNull(message = "Status is required")
        AttendanceStatus status,

        @Size(max = 500, message = "Note must not exceed 500 characters")
        String note
) {
}
