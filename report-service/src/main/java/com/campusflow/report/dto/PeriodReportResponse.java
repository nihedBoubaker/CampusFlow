package com.campusflow.report.dto;

import java.time.Instant;
import java.time.LocalDate;

public record PeriodReportResponse(
        Long reportId,
        Instant generatedAt,
        LocalDate from,
        LocalDate to,
        ReportSummaryResponse content
) {
}
