package com.campusflow.academic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record GroupRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must not exceed 100 characters")
        String name,

        @Positive(message = "Capacity must be positive")
        Integer capacity,

        @NotNull(message = "Class id is required")
        @Positive(message = "Class id must be positive")
        Long classId
) {
}
