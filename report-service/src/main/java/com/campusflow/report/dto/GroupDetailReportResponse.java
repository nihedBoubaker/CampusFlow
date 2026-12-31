package com.campusflow.report.dto;

import com.campusflow.report.client.RemoteGroupStats;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record GroupDetailReportResponse(
        Instant generatedAt,
        LocalDate from,
        LocalDate to,
        Long groupId,
        String groupName,
        String className,
        RemoteGroupStats stats,
        int studentCount,
        List<StudentStatsLine> students
) {
}
