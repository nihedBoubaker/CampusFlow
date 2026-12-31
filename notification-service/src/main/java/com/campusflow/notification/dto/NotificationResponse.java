package com.campusflow.notification.dto;

import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;

import java.time.Instant;

public record NotificationResponse(
        Long id,
        RecipientRole recipientRole,
        Long studentId,
        Long userId,
        NotificationType type,
        String title,
        String message,
        boolean read,
        Instant createdAt,
        Instant readAt,
        String eventId
) {
}
