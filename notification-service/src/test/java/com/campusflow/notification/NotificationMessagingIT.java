package com.campusflow.notification;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;
import com.campusflow.notification.messaging.NotificationEventConsumer;
import com.campusflow.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that events consumed from RabbitMQ are really persisted in the
 * notification database and that redelivered events do not create duplicates.
 * Uses its own in-memory database so the REST integration test stays isolated.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:campusflow_notification_messaging_test;MODE=MySQL;"
        + "DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;NON_KEYWORDS=DATE,VALUE,KEY,USER,YEAR,MONTH,DAY")
class NotificationMessagingIT {

    @Autowired
    private NotificationEventConsumer consumer;
    @Autowired
    private NotificationRepository notificationRepository;

    private List<Notification> notificationsOfEvent(String baseEventId) {
        return notificationRepository.findAll().stream()
                .filter(notification -> notification.getEventId() != null && notification.getEventId().startsWith(baseEventId))
                .toList();
    }

    private AttendanceCreatedEvent createdEvent(String eventId, String status, boolean atRisk) {
        return new AttendanceCreatedEvent(eventId, 31L, 2L, "Yassine Benali", 4L,
                "Seance 1 - Spring Boot Fundamentals", 1L, 1L, LocalDate.parse("2026-12-14"), status, atRisk,
                40.0, 25.0, Instant.parse("2027-01-10T08:00:00Z"));
    }

    @Test
    void absentAttendanceEventIsStoredOnceForStudentAndAdministrators() {
        String eventId = "it-absent-at-risk";
        AttendanceCreatedEvent event = createdEvent(eventId, "ABSENT", true);

        consumer.onAttendanceCreated(event);
        consumer.onAttendanceCreated(event);

        List<Notification> notifications = notificationsOfEvent(eventId);
        assertEquals(2, notifications.size());

        Notification student = notifications.stream()
                .filter(notification -> notification.getEventId().equals(eventId + ":STUDENT")).findFirst().orElseThrow();
        assertEquals(RecipientRole.STUDENT, student.getRecipientRole());
        assertEquals(2L, student.getStudentId());
        assertNull(student.getUserId());
        assertEquals(NotificationType.ABSENCE_RECORDED, student.getType());
        assertEquals("Absence enregistrée", student.getTitle());
        assertEquals("Une absence a été enregistrée pour Yassine Benali lors de la séance "
                + "'Seance 1 - Spring Boot Fundamentals' du 2026-12-14.", student.getMessage());
        assertFalse(student.isRead());
        assertNull(student.getReadAt());

        Notification admin = notifications.stream()
                .filter(notification -> notification.getEventId().equals(eventId + ":ADMIN")).findFirst().orElseThrow();
        assertEquals(RecipientRole.ADMIN, admin.getRecipientRole());
        assertNull(admin.getStudentId());
        assertEquals(NotificationType.ABSENCE_THRESHOLD_EXCEEDED, admin.getType());
        assertEquals("Seuil d'absence dépassé", admin.getTitle());
        assertEquals("L'étudiant Yassine Benali (id 2) a un taux d'absence injustifiée de 40.0% "
                + "(seuil autorisé : 25.0%).", admin.getMessage());
    }

    @Test
    void absentAttendanceBelowThresholdStoresOnlyTheStudentNotification() {
        String eventId = "it-absent-below-threshold";

        consumer.onAttendanceCreated(createdEvent(eventId, "ABSENT", false));

        List<Notification> notifications = notificationsOfEvent(eventId);
        assertEquals(1, notifications.size());
        assertEquals(eventId + ":STUDENT", notifications.get(0).getEventId());
        assertTrue(notifications.stream().noneMatch(notification -> notification.getRecipientRole() == RecipientRole.ADMIN));
    }

    @Test
    void nonAbsentAttendanceEventIsNotStored() {
        String eventId = "it-present";

        consumer.onAttendanceCreated(createdEvent(eventId, "PRESENT", true));

        assertTrue(notificationsOfEvent(eventId).isEmpty());
    }

    @Test
    void statusChangeToAbsentIsStoredAndOtherTransitionsAreIgnored() {
        String eventId = "it-status-to-absent";
        consumer.onAttendanceStatusChanged(new AttendanceStatusChangedEvent(eventId, 32L, 3L, "Chloe Martin", 5L,
                "Seance 2 - Microservices", LocalDate.parse("2026-12-15"), "LATE", "ABSENT", null, false,
                50.0, 25.0, Instant.parse("2027-01-11T08:00:00Z")));

        List<Notification> notifications = notificationsOfEvent(eventId);
        assertEquals(1, notifications.size());
        Notification student = notifications.get(0);
        assertEquals(eventId + ":STUDENT", student.getEventId());
        assertEquals(RecipientRole.STUDENT, student.getRecipientRole());
        assertEquals(3L, student.getStudentId());
        assertEquals(NotificationType.ABSENCE_RECORDED, student.getType());
        assertEquals("Une absence a été enregistrée pour Chloe Martin lors de la séance "
                + "'Seance 2 - Microservices' du 2026-12-15.", student.getMessage());

        String ignoredEventId = "it-status-ignored";
        consumer.onAttendanceStatusChanged(new AttendanceStatusChangedEvent(ignoredEventId, 33L, 3L, "Chloe Martin", 5L,
                "Seance 2 - Microservices", LocalDate.parse("2026-12-15"), "ABSENT", "PRESENT", null, false,
                50.0, 25.0, Instant.parse("2027-01-11T09:00:00Z")));
        consumer.onAttendanceStatusChanged(new AttendanceStatusChangedEvent(ignoredEventId + "-2", 34L, 3L, "Chloe Martin", 5L,
                "Seance 2 - Microservices", LocalDate.parse("2026-12-15"), "PRESENT", "LATE", null, false,
                50.0, 25.0, Instant.parse("2027-01-11T09:05:00Z")));
        assertTrue(notificationsOfEvent(ignoredEventId).isEmpty());
    }

    @Test
    void justificationDecisionsAreStoredOnceWithTheirMessage() {
        String approvedEventId = "it-justification-approved";
        JustificationDecidedEvent approved = new JustificationDecidedEvent(approvedEventId, 2L, 8L, 5L,
                JustificationDecision.APPROVED, null, Instant.parse("2027-01-12T10:00:00Z"));

        consumer.onJustificationDecided(approved);
        consumer.onJustificationDecided(approved);

        List<Notification> approvedNotifications = notificationsOfEvent(approvedEventId);
        assertEquals(1, approvedNotifications.size());
        Notification approvedNotification = approvedNotifications.get(0);
        assertEquals(approvedEventId, approvedNotification.getEventId());
        assertEquals(RecipientRole.STUDENT, approvedNotification.getRecipientRole());
        assertEquals(5L, approvedNotification.getStudentId());
        assertEquals(NotificationType.JUSTIFICATION_APPROVED, approvedNotification.getType());
        assertEquals("Justificatif approuvé", approvedNotification.getTitle());
        assertEquals("Votre justificatif n°2 a été approuvé. L'absence correspondante a été marquée "
                + "comme justifiée (EXCUSED).", approvedNotification.getMessage());

        String rejectedEventId = "it-justification-rejected";
        consumer.onJustificationDecided(new JustificationDecidedEvent(rejectedEventId, 3L, 10L, 2L,
                JustificationDecision.REJECTED, "Document illisible", Instant.parse("2027-01-12T10:05:00Z")));
        consumer.onJustificationDecided(new JustificationDecidedEvent(rejectedEventId, 3L, 10L, 2L,
                JustificationDecision.REJECTED, "Document illisible", Instant.parse("2027-01-12T10:05:00Z")));

        List<Notification> rejectedNotifications = notificationsOfEvent(rejectedEventId);
        assertEquals(1, rejectedNotifications.size());
        Notification rejectedNotification = rejectedNotifications.get(0);
        assertEquals(rejectedEventId, rejectedNotification.getEventId());
        assertEquals(RecipientRole.STUDENT, rejectedNotification.getRecipientRole());
        assertEquals(2L, rejectedNotification.getStudentId());
        assertEquals(NotificationType.JUSTIFICATION_REJECTED, rejectedNotification.getType());
        assertEquals("Justificatif rejeté", rejectedNotification.getTitle());
        assertEquals("Votre justificatif n°3 a été rejeté. Motif : Document illisible", rejectedNotification.getMessage());
    }

    @Test
    void eventIdUniqueIndexRejectsDuplicatesAsFinalSafeguard() {
        notificationRepository.saveAndFlush(Notification.builder()
                .recipientRole(RecipientRole.ADMIN)
                .type(NotificationType.INFO)
                .title("Premier")
                .message("Premier message")
                .read(false)
                .eventId("it-unique-event-id")
                .build());

        assertThrows(DataIntegrityViolationException.class, () -> notificationRepository.saveAndFlush(Notification.builder()
                .recipientRole(RecipientRole.ADMIN)
                .type(NotificationType.INFO)
                .title("Doublon")
                .message("Doublon message")
                .read(false)
                .eventId("it-unique-event-id")
                .build()));

        assertEquals(1, notificationsOfEvent("it-unique-event-id").size());
    }
}
