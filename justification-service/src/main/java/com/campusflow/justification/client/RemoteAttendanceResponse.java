package com.campusflow.justification.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteAttendanceResponse(
        Long id,
        Long studentId,
        Long sessionId,
        Long subjectId,
        Long groupId,
        LocalDate sessionDate,
        String status,
        String note,
        Long recordedBy,
        Long justificationId
) {
}
