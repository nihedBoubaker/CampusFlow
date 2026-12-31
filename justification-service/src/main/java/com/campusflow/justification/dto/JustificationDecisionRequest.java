package com.campusflow.justification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JustificationDecisionRequest(
        @NotBlank(message = "rejectionReason is required when rejecting a justification")
        @Size(max = 500, message = "rejectionReason must not exceed 500 characters")
        String rejectionReason
) {
}
