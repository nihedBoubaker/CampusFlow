package com.campusflow.report.dto;

public record GroupReportResponse(
        Long groupId,
        String groupName,
        String className,
        int studentCount,
        int total,
        int present,
        int late,
        int absent,
        int excused,
        double presenceRate,
        double absenceRate,
        double justifiedAbsenceRate
) {
}
