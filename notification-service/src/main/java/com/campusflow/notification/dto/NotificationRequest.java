package com.campusflow.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NotificationRequest(
        @NotBlank(message = "recipientRole is required (STUDENT or ADMIN)")
        String recipientRole,
        Long studentId,
        Long userId,
        @NotBlank(message = "type is required")
        String type,
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must not exceed 200 characters")
        String title,
        @NotBlank(message = "message is required")
        @Size(max = 1000, message = "message must not exceed 1000 characters")
        String message
) {
}
