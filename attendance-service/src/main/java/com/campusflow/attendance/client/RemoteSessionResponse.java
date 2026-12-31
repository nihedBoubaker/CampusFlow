package com.campusflow.attendance.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.time.LocalTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteSessionResponse(
        Long id,
        String title,
        Long subjectId,
        String subjectCode,
        String subjectName,
        Long groupId,
        String groupName,
        Long professorId,
        String room,
        LocalDate date,
        LocalTime startTime,
        LocalTime endTime
) {
}
