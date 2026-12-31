package com.campusflow.report.dto;

public record StudentAtRiskResponse(
        Long studentId,
        String studentNumber,
        String firstName,
        String lastName,
        int totalSessions,
        int absent,
        double absenceRate,
        double thresholdPercent
) {
}
