package com.campusflow.report.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDate;

public record ReportHistoryDetailResponse(
        Long id,
        String type,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        Long targetId,
        Long generatedBy,
        Instant generatedAt,
        JsonNode content
) {
}
