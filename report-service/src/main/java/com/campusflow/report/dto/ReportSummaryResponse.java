package com.campusflow.report.dto;

import com.campusflow.report.client.RemoteStatsSummary;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record ReportSummaryResponse(
        Instant generatedAt,
        LocalDate from,
        LocalDate to,
        RemoteStatsSummary summary,
        int atRiskCount,
        List<StudentAtRiskResponse> atRiskStudents,
        List<GroupReportResponse> groups,
        List<SubjectReportResponse> subjects
) {
}
