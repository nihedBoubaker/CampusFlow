package com.campusflow.attendance.dto;

public record StatsSummaryResponse(
        int total,
        int present,
        int late,
        int absent,
        int excused,
        double presenceRate,
        double absenceRate,
        double justifiedAbsenceRate,
        double thresholdPercent
) {
}
