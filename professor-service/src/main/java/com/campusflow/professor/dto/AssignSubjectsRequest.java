package com.campusflow.professor.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record AssignSubjectsRequest(
        @NotEmpty(message = "At least one subject id is required")
        List<@Positive(message = "Subject id must be positive") Long> subjectIds
) {
}
