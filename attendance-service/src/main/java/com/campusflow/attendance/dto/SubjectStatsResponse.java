package com.campusflow.attendance.dto;

public record SubjectStatsResponse(
        Long subjectId,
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
