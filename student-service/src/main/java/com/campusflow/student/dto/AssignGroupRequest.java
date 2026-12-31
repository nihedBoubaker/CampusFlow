package com.campusflow.student.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AssignGroupRequest(
        @NotNull(message = "Group id is required")
        @Positive(message = "Group id must be positive")
        Long groupId
) {
}
