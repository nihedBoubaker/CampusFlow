package com.campusflow.notification.messaging;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.EventTopology;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.notification.service.NotificationEventService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * RabbitMQ listeners of notification-service. Each queue is bound to a single
 * event type, so the JSON payload is converted to the matching event record.
 * Any exception thrown here triggers the configured retry (3 attempts with
 * exponential backoff) before the message is dead-lettered.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationEventConsumer {

    private final NotificationEventService notificationEventService;

    @RabbitListener(queues = EventTopology.NOTIFICATION_ATTENDANCE_QUEUE)
    // Listener de notification.attendance.queue : chaque événement JSON est converti puis traité de façon idempotente.
    public void onAttendanceCreated(AttendanceCreatedEvent event) {
        log.info("Received AttendanceCreatedEvent {} (attendance {}, student {}, status {})",
                event.eventId(), event.attendanceId(), event.studentId(), event.status());
        notificationEventService.handleAttendanceCreated(event);
    }

    @RabbitListener(queues = EventTopology.NOTIFICATION_ATTENDANCE_STATUS_QUEUE)
    // Listener notification.attendance-status.queue : seules les transitions vers ABSENT créent des notifications.
    public void onAttendanceStatusChanged(AttendanceStatusChangedEvent event) {
        log.info("Received AttendanceStatusChangedEvent {} (attendance {}, {} -> {})",
                event.eventId(), event.attendanceId(), event.previousStatus(), event.newStatus());
        notificationEventService.handleAttendanceStatusChanged(event);
    }

    @RabbitListener(queues = EventTopology.NOTIFICATION_JUSTIFICATION_QUEUE)
    // Listener notification.justification.queue : crée une notification d'approbation ou de rejet pour l'étudiant.
    public void onJustificationDecided(JustificationDecidedEvent event) {
        log.info("Received JustificationDecidedEvent {} (justification {}, decision {})",
                event.eventId(), event.justificationId(), event.decision());
        notificationEventService.handleJustificationDecided(event);
    }
}
