package com.campusflow.justification.dto;

import com.campusflow.justification.entity.JustificationStatus;

import java.time.Instant;

public record JustificationResponse(
        Long id,
        Long attendanceId,
        Long studentId,
        String reason,
        String fileName,
        String contentType,
        long fileSize,
        JustificationStatus status,
        Long reviewedBy,
        Instant reviewedAt,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt
) {
}
