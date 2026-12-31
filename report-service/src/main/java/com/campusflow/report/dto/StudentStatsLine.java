package com.campusflow.report.dto;

import com.campusflow.report.client.RemoteStudentStats;

public record StudentStatsLine(
        Long studentId,
        String studentNumber,
        String firstName,
        String lastName,
        RemoteStudentStats stats
) {
}
