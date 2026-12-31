package com.campusflow.academic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

public record SessionRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 150, message = "Title must not exceed 150 characters")
        String title,

        @NotNull(message = "Subject id is required")
        @Positive(message = "Subject id must be positive")
        Long subjectId,

        @NotNull(message = "Group id is required")
        @Positive(message = "Group id must be positive")
        Long groupId,

        @NotNull(message = "Professor id is required")
        @Positive(message = "Professor id must be positive")
        Long professorId,

        @Size(max = 50, message = "Room must not exceed 50 characters")
        String room,

        @NotNull(message = "Date is required")
        LocalDate date,

        @NotNull(message = "Start time is required")
        LocalTime startTime,

        @NotNull(message = "End time is required")
        LocalTime endTime
) {
}
