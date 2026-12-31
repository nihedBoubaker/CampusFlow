package com.campusflow.common.events;

/**
 * Published by justification-service when an administrator approves or rejects
 * a justification. notification-service stores a notification for the student.
 */
public record JustificationDecidedEvent(
        String eventId,
        Long justificationId,
        Long attendanceId,
        Long studentId,
        JustificationDecision decision,
        String rejectionReason,
        java.time.Instant occurredAt
) implements DomainEvent {

    @Override
    // Clé de routage vers notification.justification.queue.
    public String routingKey() {
        return EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY;
    }
}
