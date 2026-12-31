package com.campusflow.academic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ClassRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must not exceed 100 characters")
        String name,

        @NotBlank(message = "Level is required")
        @Size(max = 20, message = "Level must not exceed 20 characters")
        String level,

        @NotNull(message = "Department id is required")
        @Positive(message = "Department id must be positive")
        Long departmentId
) {
}
