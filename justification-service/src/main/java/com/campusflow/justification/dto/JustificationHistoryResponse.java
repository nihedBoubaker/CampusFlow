package com.campusflow.justification.dto;

import com.campusflow.justification.entity.HistoryAction;

import java.time.Instant;

public record JustificationHistoryResponse(
        Long id,
        Long justificationId,
        HistoryAction action,
        Long performedBy,
        String comment,
        Instant createdAt
) {
}
