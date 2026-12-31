package com.campusflow.report.dto;

import com.campusflow.report.client.RemoteAttendanceResponse;
import com.campusflow.report.client.RemoteStudentStats;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record StudentReportResponse(
        Instant generatedAt,
        LocalDate from,
        LocalDate to,
        Long studentId,
        String studentNumber,
        String firstName,
        String lastName,
        String email,
        Long groupId,
        RemoteStudentStats stats,
        List<RemoteAttendanceResponse> attendances
) {
}
