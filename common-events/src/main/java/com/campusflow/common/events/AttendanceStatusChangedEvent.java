package com.campusflow.common.events;

/**
 * Published by attendance-service when an existing attendance record changes
 * status. notification-service only reacts when a record becomes ABSENT.
 */
public record AttendanceStatusChangedEvent(
        String eventId,
        Long attendanceId,
        Long studentId,
        String studentName,
        Long sessionId,
        String sessionTitle,
        java.time.LocalDate sessionDate,
        String previousStatus,
        String newStatus,
        Long justificationId,
        boolean atRisk,
        double absenceRate,
        double thresholdPercent,
        java.time.Instant occurredAt
) implements DomainEvent {

    @Override
    // Clé de routage vers notification.attendance-status.queue.
    public String routingKey() {
        return EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY;
    }
}
