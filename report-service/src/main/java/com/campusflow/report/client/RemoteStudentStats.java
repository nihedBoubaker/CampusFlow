package com.campusflow.report.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteStudentStats(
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
