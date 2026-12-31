package com.campusflow.report.dto;

public record SubjectReportResponse(
        Long subjectId,
        String subjectCode,
        String subjectName,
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
