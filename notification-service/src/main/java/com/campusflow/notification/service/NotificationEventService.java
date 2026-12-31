package com.campusflow.notification.service;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;
import com.campusflow.notification.repository.NotificationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Turns RabbitMQ domain events into persisted notifications.
 *
 * Idempotency: every notification stores the eventId that produced it in a
 * unique column. Before inserting, the service checks existsByEventId, so a
 * message redelivered by RabbitMQ (consumer restart, network failure, retry)
 * is acknowledged without creating a duplicate row. The unique index is the
 * final safety net against concurrent deliveries.
 */
@Service
@Slf4j
public class NotificationEventService {

    private final NotificationRepository notificationRepository;

    public NotificationEventService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    // Seules les absences (ABSENT) déclenchent une notification ; les autres statuts sont ignorés.
    public void handleAttendanceCreated(AttendanceCreatedEvent event) {
        if (!"ABSENT".equalsIgnoreCase(event.status())) {
            log.info("Ignoring attendance.created event {}: status {} does not produce a notification",
                    event.eventId(), event.status());
            return;
        }
        createAbsenceNotifications(event.eventId(), event.studentId(), event.studentName(), event.sessionTitle(),
                event.sessionDate(), event.atRisk(), event.absenceRate(), event.thresholdPercent());
    }

    @Transactional
    // Réagit uniquement quand le statut passe à ABSENT (ex. LATE -> ABSENT).
    public void handleAttendanceStatusChanged(AttendanceStatusChangedEvent event) {
        boolean becameAbsent = "ABSENT".equalsIgnoreCase(event.newStatus())
                && !"ABSENT".equalsIgnoreCase(event.previousStatus());
        if (!becameAbsent) {
            log.info("Ignoring attendance.status.changed event {}: transition {} -> {} is not an absence",
                    event.eventId(), event.previousStatus(), event.newStatus());
            return;
        }
        createAbsenceNotifications(event.eventId(), event.studentId(), event.studentName(), event.sessionTitle(),
                event.sessionDate(), event.atRisk(), event.absenceRate(), event.thresholdPercent());
    }

    @Transactional
    // Consomme la décision du justificatif : APPROVED ou REJECTED, avec le motif de rejet le cas échéant.
    public void handleJustificationDecided(JustificationDecidedEvent event) {
        if (notificationRepository.existsByEventId(event.eventId())) {
            log.info("Duplicate justification.decided event {} ignored (justification {})",
                    event.eventId(), event.justificationId());
            return;
        }
        NotificationType type;
        String title;
        String message;
        if (event.decision() == JustificationDecision.APPROVED) {
            type = NotificationType.JUSTIFICATION_APPROVED;
            title = "Justificatif approuvé";
            message = "Votre justificatif n°" + event.justificationId()
                    + " a été approuvé. L'absence correspondante a été marquée comme justifiée (EXCUSED).";
        } else {
            type = NotificationType.JUSTIFICATION_REJECTED;
            title = "Justificatif rejeté";
            String reason = event.rejectionReason() == null ? "non précisé" : event.rejectionReason();
            message = "Votre justificatif n°" + event.justificationId() + " a été rejeté. Motif : " + reason;
        }
        persist(RecipientRole.STUDENT, event.studentId(), null, type, title, message, event.eventId());
    }

    // Notifie toujours l'étudiant ; si atRisk est vrai, alerte aussi les administrateurs. Les clés d'idempotence sont suffixées :STUDENT et :ADMIN.
    private void createAbsenceNotifications(String baseEventId, Long studentId, String studentName, String sessionTitle,
                                            LocalDate sessionDate, boolean atRisk, double absenceRate, double thresholdPercent) {
        String studentEventId = baseEventId + ":STUDENT";
        if (notificationRepository.existsByEventId(studentEventId)) {
            log.info("Duplicate absence event {} ignored for student {}", studentEventId, studentId);
        } else {
            persist(RecipientRole.STUDENT, studentId, null, NotificationType.ABSENCE_RECORDED,
                    "Absence enregistrée",
                    "Une absence a été enregistrée pour " + studentName
                            + " lors de la séance '" + sessionTitle + "' du " + sessionDate + ".",
                    studentEventId);
        }
        if (!atRisk) {
            return;
        }
        String adminEventId = baseEventId + ":ADMIN";
        if (notificationRepository.existsByEventId(adminEventId)) {
            log.info("Duplicate absence event {} ignored for administrators", adminEventId);
            return;
        }
        persist(RecipientRole.ADMIN, null, null, NotificationType.ABSENCE_THRESHOLD_EXCEEDED,
                "Seuil d'absence dépassé",
                "L'étudiant " + studentName + " (id " + studentId + ") a un taux d'absence injustifiée de "
                        + absenceRate + "% (seuil autorisé : " + thresholdPercent + "%).",
                adminEventId);
    }

    // Enregistre la notification en base avec l'eventId source (contrainte unique) pour garantir l'idempotence.
    private void persist(RecipientRole role, Long studentId, Long userId, NotificationType type,
                         String title, String message, String eventId) {
        Notification notification = notificationRepository.save(Notification.builder()
                .recipientRole(role)
                .studentId(studentId)
                .userId(userId)
                .type(type)
                .title(title)
                .message(message)
                .read(false)
                .eventId(eventId)
                .build());
        log.info("Notification {} created from event {} (type={}, recipient={})",
                notification.getId(), eventId, type, role);
    }
}
