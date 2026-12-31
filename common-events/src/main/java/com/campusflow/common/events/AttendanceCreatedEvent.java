package com.campusflow.common.events;

/**
 * Published by attendance-service after an attendance record is committed.
 * For an ABSENT record, notification-service creates a notification for the
 * student and, when atRisk is true, an alert for administrators.
 */
public record AttendanceCreatedEvent(
        String eventId,
        Long attendanceId,
        Long studentId,
        String studentName,
        Long sessionId,
        String sessionTitle,
        Long subjectId,
        Long groupId,
        java.time.LocalDate sessionDate,
        String status,
        boolean atRisk,
        double absenceRate,
        double thresholdPercent,
        java.time.Instant occurredAt
) implements DomainEvent {

    @Override
    // Clé de routage vers notification.attendance.queue.
    public String routingKey() {
        return EventTopology.ATTENDANCE_CREATED_ROUTING_KEY;
    }
}
