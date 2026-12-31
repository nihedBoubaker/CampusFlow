package com.campusflow.notification.service;

import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.EventTopology;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;
import com.campusflow.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationEventServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @InjectMocks
    private NotificationEventService notificationEventService;

    private void stubSave() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(100L);
            return notification;
        });
    }

    private AttendanceCreatedEvent createdEvent(String eventId, String status, boolean atRisk,
                                                double absenceRate, double thresholdPercent) {
        return new AttendanceCreatedEvent(eventId, 12L, 2L, "Yassine Benali", 4L,
                "Seance 1 - Spring Boot Fundamentals", 1L, 1L, LocalDate.parse("2026-12-14"), status, atRisk,
                absenceRate, thresholdPercent, Instant.parse("2026-12-14T10:00:00Z"));
    }

    private AttendanceStatusChangedEvent statusEvent(String eventId, String previousStatus, String newStatus, boolean atRisk) {
        return new AttendanceStatusChangedEvent(eventId, 13L, 3L, "Chloe Martin", 5L,
                "Seance 2 - Microservices", LocalDate.parse("2026-12-15"), previousStatus, newStatus, null, atRisk,
                50.0, 25.0, Instant.parse("2026-12-15T09:00:00Z"));
    }

    private JustificationDecidedEvent justificationEvent(String eventId, long justificationId, long attendanceId,
                                                         long studentId, JustificationDecision decision, String rejectionReason) {
        return new JustificationDecidedEvent(eventId, justificationId, attendanceId, studentId, decision,
                rejectionReason, Instant.parse("2026-12-16T11:00:00Z"));
    }

    @Test
    void attendanceCreatedForAbsentStudentBelowThresholdCreatesOnlyAStudentNotification() {
        stubSave();

        notificationEventService.handleAttendanceCreated(createdEvent("evt-1", "ABSENT", false, 20.0, 25.0));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        Notification notification = captor.getValue();
        assertEquals(RecipientRole.STUDENT, notification.getRecipientRole());
        assertEquals(2L, notification.getStudentId());
        assertNull(notification.getUserId());
        assertEquals(NotificationType.ABSENCE_RECORDED, notification.getType());
        assertEquals("Absence enregistrée", notification.getTitle());
        assertEquals("Une absence a été enregistrée pour Yassine Benali lors de la séance "
                + "'Seance 1 - Spring Boot Fundamentals' du 2026-12-14.", notification.getMessage());
        assertFalse(notification.isRead());
        assertEquals("evt-1:STUDENT", notification.getEventId());
        verify(notificationRepository).existsByEventId("evt-1:STUDENT");
        verify(notificationRepository, never()).existsByEventId("evt-1:ADMIN");
    }

    @Test
    void attendanceCreatedForAtRiskAbsentStudentCreatesStudentAndAdminNotifications() {
        stubSave();

        notificationEventService.handleAttendanceCreated(createdEvent("evt-2", "ABSENT", true, 40.0, 25.0));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(captor.capture());
        List<Notification> notifications = captor.getAllValues();

        Notification student = notifications.get(0);
        assertEquals(RecipientRole.STUDENT, student.getRecipientRole());
        assertEquals(2L, student.getStudentId());
        assertEquals(NotificationType.ABSENCE_RECORDED, student.getType());
        assertEquals("evt-2:STUDENT", student.getEventId());

        Notification admin = notifications.get(1);
        assertEquals(RecipientRole.ADMIN, admin.getRecipientRole());
        assertNull(admin.getStudentId());
        assertEquals(NotificationType.ABSENCE_THRESHOLD_EXCEEDED, admin.getType());
        assertEquals("Seuil d'absence dépassé", admin.getTitle());
        assertEquals("L'étudiant Yassine Benali (id 2) a un taux d'absence injustifiée de 40.0% "
                + "(seuil autorisé : 25.0%).", admin.getMessage());
        assertFalse(admin.isRead());
        assertEquals("evt-2:ADMIN", admin.getEventId());
    }

    @Test
    void attendanceCreatedWithNonAbsentStatusIsIgnored() {
        notificationEventService.handleAttendanceCreated(createdEvent("evt-3", "PRESENT", true, 40.0, 25.0));
        notificationEventService.handleAttendanceCreated(createdEvent("evt-4", "LATE", true, 40.0, 25.0));

        verifyNoInteractions(notificationRepository);
    }

    @Test
    void redeliveredAttendanceEventSkipsAlreadyPersistedNotifications() {
        when(notificationRepository.existsByEventId("evt-5:STUDENT")).thenReturn(true);
        when(notificationRepository.existsByEventId("evt-5:ADMIN")).thenReturn(true);

        notificationEventService.handleAttendanceCreated(createdEvent("evt-5", "ABSENT", true, 40.0, 25.0));

        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void redeliveredAttendanceEventStillCreatesTheMissingAdminAlert() {
        when(notificationRepository.existsByEventId("evt-6:STUDENT")).thenReturn(true);
        when(notificationRepository.existsByEventId("evt-6:ADMIN")).thenReturn(false);
        stubSave();

        notificationEventService.handleAttendanceCreated(createdEvent("evt-6", "ABSENT", true, 40.0, 25.0));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals(RecipientRole.ADMIN, captor.getValue().getRecipientRole());
        assertEquals("evt-6:ADMIN", captor.getValue().getEventId());
    }

    @Test
    void statusChangeToAbsentCreatesNotifications() {
        stubSave();

        notificationEventService.handleAttendanceStatusChanged(statusEvent("evt-s1", "LATE", "ABSENT", true));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(captor.capture());
        List<Notification> notifications = captor.getAllValues();

        Notification student = notifications.get(0);
        assertEquals(RecipientRole.STUDENT, student.getRecipientRole());
        assertEquals(3L, student.getStudentId());
        assertEquals(NotificationType.ABSENCE_RECORDED, student.getType());
        assertEquals("Une absence a été enregistrée pour Chloe Martin lors de la séance "
                + "'Seance 2 - Microservices' du 2026-12-15.", student.getMessage());
        assertEquals("evt-s1:STUDENT", student.getEventId());

        Notification admin = notifications.get(1);
        assertEquals(RecipientRole.ADMIN, admin.getRecipientRole());
        assertEquals(NotificationType.ABSENCE_THRESHOLD_EXCEEDED, admin.getType());
        assertEquals("L'étudiant Chloe Martin (id 3) a un taux d'absence injustifiée de 50.0% "
                + "(seuil autorisé : 25.0%).", admin.getMessage());
        assertEquals("evt-s1:ADMIN", admin.getEventId());
    }

    @Test
    void statusChangesThatDoNotLeadToAbsenceAreIgnored() {
        notificationEventService.handleAttendanceStatusChanged(statusEvent("evt-s2", "ABSENT", "PRESENT", false));
        notificationEventService.handleAttendanceStatusChanged(statusEvent("evt-s3", "ABSENT", "ABSENT", false));
        notificationEventService.handleAttendanceStatusChanged(statusEvent("evt-s4", "PRESENT", "LATE", false));

        verifyNoInteractions(notificationRepository);
    }

    @Test
    void approvedJustificationCreatesNotificationForTheStudent() {
        stubSave();

        notificationEventService.handleJustificationDecided(
                justificationEvent("evt-j1", 2L, 8L, 5L, JustificationDecision.APPROVED, null));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        Notification notification = captor.getValue();
        assertEquals(RecipientRole.STUDENT, notification.getRecipientRole());
        assertEquals(5L, notification.getStudentId());
        assertEquals(NotificationType.JUSTIFICATION_APPROVED, notification.getType());
        assertEquals("Justificatif approuvé", notification.getTitle());
        assertEquals("Votre justificatif n°2 a été approuvé. L'absence correspondante a été marquée "
                + "comme justifiée (EXCUSED).", notification.getMessage());
        assertFalse(notification.isRead());
        assertEquals("evt-j1", notification.getEventId());
    }

    @Test
    void rejectedJustificationCreatesNotificationWithReason() {
        stubSave();

        notificationEventService.handleJustificationDecided(
                justificationEvent("evt-j2", 3L, 10L, 2L, JustificationDecision.REJECTED, "Document illisible"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        Notification notification = captor.getValue();
        assertEquals(RecipientRole.STUDENT, notification.getRecipientRole());
        assertEquals(2L, notification.getStudentId());
        assertEquals(NotificationType.JUSTIFICATION_REJECTED, notification.getType());
        assertEquals("Justificatif rejeté", notification.getTitle());
        assertEquals("Votre justificatif n°3 a été rejeté. Motif : Document illisible", notification.getMessage());
        assertEquals("evt-j2", notification.getEventId());
    }

    @Test
    void rejectedJustificationWithoutReasonFallsBackToAPlaceholder() {
        stubSave();

        notificationEventService.handleJustificationDecided(
                justificationEvent("evt-j3", 4L, 11L, 3L, JustificationDecision.REJECTED, null));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals("Votre justificatif n°4 a été rejeté. Motif : non précisé", captor.getValue().getMessage());
    }

    @Test
    void redeliveredJustificationDecisionIsIgnored() {
        when(notificationRepository.existsByEventId("evt-j4")).thenReturn(true);

        notificationEventService.handleJustificationDecided(
                justificationEvent("evt-j4", 5L, 12L, 4L, JustificationDecision.APPROVED, null));

        verify(notificationRepository).existsByEventId("evt-j4");
        verify(notificationRepository, never()).save(any(Notification.class));
    }

    @Test
    void persistenceFailurePropagatesSoRabbitMqCanRetryTheMessage() {
        when(notificationRepository.save(any(Notification.class))).thenThrow(new IllegalStateException("database unavailable"));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                notificationEventService.handleAttendanceCreated(createdEvent("evt-7", "ABSENT", false, 20.0, 25.0)));

        assertEquals("database unavailable", ex.getMessage());
        assertEquals(EventTopology.ATTENDANCE_CREATED_ROUTING_KEY, createdEvent("evt-7", "ABSENT", false, 20.0, 25.0).routingKey());
    }
}
