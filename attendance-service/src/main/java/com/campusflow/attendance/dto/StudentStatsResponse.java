package com.campusflow.attendance.dto;

public record StudentStatsResponse(
        Long studentId,
        int totalSessions,
        int present,
        int late,
        int absent,
        int excused,
        double presenceRate,
        double absenceRate,
        double justifiedAbsenceRate,
        double thresholdPercent,
        boolean atRisk
) {
}
