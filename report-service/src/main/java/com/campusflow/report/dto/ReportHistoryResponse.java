package com.campusflow.report.dto;

import java.time.Instant;
import java.time.LocalDate;

public record ReportHistoryResponse(
        Long id,
        String type,
        String title,
        LocalDate fromDate,
        LocalDate toDate,
        Long targetId,
        Long generatedBy,
        Instant generatedAt
) {
}
