package com.campusflow.academic.dto;

import java.time.LocalDate;
import java.util.List;

public record TimetableResponse(
        Long groupId,
        String groupName,
        Long professorId,
        LocalDate from,
        LocalDate to,
        int totalSessions,
        List<DaySchedule> days
) {
    public record DaySchedule(
            LocalDate date,
            String dayOfWeek,
            List<SessionResponse> sessions
    ) {
    }
}
