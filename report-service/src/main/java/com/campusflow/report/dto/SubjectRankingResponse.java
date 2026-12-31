package com.campusflow.report.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record SubjectRankingResponse(
        Instant generatedAt,
        LocalDate from,
        LocalDate to,
        int limit,
        List<SubjectReportResponse> subjects
) {
}
