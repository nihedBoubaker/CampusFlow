package com.campusflow.notification.service;

import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.security.SecurityUtils;
import com.campusflow.notification.dto.NotificationRequest;
import com.campusflow.notification.dto.NotificationResponse;
import com.campusflow.notification.dto.UnreadCountResponse;
import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;
import com.campusflow.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @InjectMocks
    private NotificationService notificationService;

    private AuthenticatedUser admin() {
        return new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null);
    }

    private AuthenticatedUser professor(long userId) {
        return new AuthenticatedUser(userId, "prof" + userId + "@campusflow.com", "PROFESSOR", null, 1L);
    }

    private AuthenticatedUser student(long studentId) {
        return new AuthenticatedUser(3L + studentId, "student" + studentId + "@campusflow.com", "STUDENT", studentId, null);
    }

    private Notification notification(Long id, RecipientRole role, Long studentId, Long userId, boolean read) {
        return Notification.builder()
                .id(id)
                .recipientRole(role)
                .studentId(studentId)
                .userId(userId)
                .type(role == RecipientRole.ADMIN ? NotificationType.ABSENCE_THRESHOLD_EXCEEDED : NotificationType.ABSENCE_RECORDED)
                .title("Titre " + id)
                .message("Message " + id)
                .read(read)
                .readAt(read ? Instant.parse("2026-12-20T10:00:00Z") : null)
                .build();
    }

    @Test
    void createNormalizesFieldsPersistsUnreadNotificationAndMapsResponse() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification saved = invocation.getArgument(0);
            saved.setId(7L);
            return saved;
        });

        NotificationResponse response = notificationService.create(
                new NotificationRequest(" student ", 2L, null, " absence_recorded ", "  Titre test  ", "  Message test  "));

        assertEquals(7L, response.id());
        assertEquals(RecipientRole.STUDENT, response.recipientRole());
        assertEquals(2L, response.studentId());
        assertNull(response.userId());
        assertEquals(NotificationType.ABSENCE_RECORDED, response.type());
        assertEquals("Titre test", response.title());
        assertEquals("Message test", response.message());
        assertEquals(false, response.read());
        assertNull(response.readAt());

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        assertEquals(false, captor.getValue().isRead());
        assertEquals("Titre test", captor.getValue().getTitle());
        assertEquals("Message test", captor.getValue().getMessage());
    }

    @Test
    void createAllowsAdminAndUserTargetedNotificationsWithoutStudent() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification saved = invocation.getArgument(0);
            saved.setId(8L);
            return saved;
        });

        NotificationResponse adminResponse = notificationService.create(
                new NotificationRequest("admin", null, null, "info", " Info ", " Message "));
        assertEquals(RecipientRole.ADMIN, adminResponse.recipientRole());
        assertNull(adminResponse.studentId());
        assertEquals(NotificationType.INFO, adminResponse.type());

        NotificationResponse userResponse = notificationService.create(
                new NotificationRequest("ADMIN", null, 12L, "INFO", "Pour utilisateur", "Message"));
        assertEquals(12L, userResponse.userId());
    }

    @Test
    void createRejectsInvalidRoleTypeAndMissingStudentId() {
        BadRequestException roleEx = assertThrows(BadRequestException.class,
                () -> notificationService.create(new NotificationRequest("PARENT", 1L, null, "INFO", "T", "M")));
        assertEquals("Invalid recipientRole 'PARENT'. Allowed values: STUDENT, ADMIN", roleEx.getMessage());

        BadRequestException typeEx = assertThrows(BadRequestException.class,
                () -> notificationService.create(new NotificationRequest("ADMIN", null, null, "unknown", "T", "M")));
        assertEquals("Invalid notification type 'unknown'. Allowed values: ABSENCE_RECORDED, ABSENCE_THRESHOLD_EXCEEDED, "
                + "JUSTIFICATION_APPROVED, JUSTIFICATION_REJECTED, INFO", typeEx.getMessage());

        BadRequestException studentEx = assertThrows(BadRequestException.class,
                () -> notificationService.create(new NotificationRequest("STUDENT", null, null, "INFO", "T", "M")));
        assertEquals("studentId is required for STUDENT notifications", studentEx.getMessage());

        verifyNoInteractions(notificationRepository);
    }

    @Test
    void findForCurrentUserResolvesScopeAccordingToRole() {
        Notification adminNotification = notification(1L, RecipientRole.ADMIN, null, null, false);
        Notification studentNotification = notification(3L, RecipientRole.STUDENT, 1L, null, false);
        Notification professorNotification = notification(9L, RecipientRole.ADMIN, null, 2L, false);

        when(notificationRepository.findByRecipientRoleOrderByCreatedAtDescIdDesc(RecipientRole.ADMIN))
                .thenReturn(List.of(adminNotification));
        when(notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, 2L))
                .thenReturn(List.of(notification(5L, RecipientRole.STUDENT, 2L, null, false)));
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(2L)).thenReturn(List.of(professorNotification));
        when(notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, 1L))
                .thenReturn(List.of(studentNotification));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(1L, notificationService.findForCurrentUser(null).get(0).id());
            assertEquals(5L, notificationService.findForCurrentUser(2L).get(0).id());

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(2L));
            List<NotificationResponse> professorNotifications = notificationService.findForCurrentUser(null);
            assertEquals(1, professorNotifications.size());
            assertEquals(9L, professorNotifications.get(0).id());
            assertEquals(2L, professorNotifications.get(0).userId());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            List<NotificationResponse> studentNotifications = notificationService.findForCurrentUser(null);
            assertEquals(1, studentNotifications.size());
            assertEquals(1L, studentNotifications.get(0).studentId());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            ForbiddenException unlinkedEx = assertThrows(ForbiddenException.class,
                    () -> notificationService.findForCurrentUser(null));
            assertEquals("This student account is not linked to a student profile", unlinkedEx.getMessage());
        }
    }

    @Test
    void findByIdRestrictsAccessToTheAddressee() {
        Notification adminNotification = notification(1L, RecipientRole.ADMIN, null, null, false);
        Notification student1Notification = notification(3L, RecipientRole.STUDENT, 1L, null, false);
        Notification professorNotification = notification(9L, RecipientRole.ADMIN, null, 2L, false);
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(adminNotification));
        when(notificationRepository.findById(3L)).thenReturn(Optional.of(student1Notification));
        when(notificationRepository.findById(9L)).thenReturn(Optional.of(professorNotification));
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(1L, notificationService.findById(1L).id());
            ForbiddenException adminEx = assertThrows(ForbiddenException.class, () -> notificationService.findById(3L));
            assertEquals("This notification is not addressed to administrators", adminEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            assertEquals(3L, notificationService.findById(3L).id());
            assertThrows(ForbiddenException.class, () -> notificationService.findById(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2L));
            ForbiddenException studentEx = assertThrows(ForbiddenException.class, () -> notificationService.findById(3L));
            assertEquals("A student can only consult their own notifications", studentEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            assertThrows(ForbiddenException.class, () -> notificationService.findById(3L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(2L));
            assertEquals(9L, notificationService.findById(9L).id());
            ForbiddenException profEx = assertThrows(ForbiddenException.class, () -> notificationService.findById(1L));
            assertEquals("You can only consult your own notifications", profEx.getMessage());
            assertThrows(ForbiddenException.class, () -> notificationService.findById(3L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class, () -> notificationService.findById(999L));
            assertEquals("Notification not found with id 999", notFound.getMessage());
        }
    }

    @Test
    void markAsReadUpdatesUnreadNotificationAndIsIdempotent() {
        Notification unread = notification(3L, RecipientRole.STUDENT, 1L, null, false);
        Notification alreadyRead = notification(4L, RecipientRole.STUDENT, 1L, null, true);
        when(notificationRepository.findById(3L)).thenReturn(Optional.of(unread));
        when(notificationRepository.findById(4L)).thenReturn(Optional.of(alreadyRead));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));

            NotificationResponse response = notificationService.markAsRead(3L);
            assertTrue(response.read());
            assertNotNull(response.readAt());
            verify(notificationRepository).save(unread);
            assertEquals(Instant.parse("2026-12-20T10:00:00Z"), alreadyRead.getReadAt());

            NotificationResponse second = notificationService.markAsRead(4L);
            assertTrue(second.read());
            assertEquals(Instant.parse("2026-12-20T10:00:00Z"), second.readAt());
        }

        securityDeniedRead();
        verify(notificationRepository, never()).save(alreadyRead);
    }

    private void securityDeniedRead() {
        Notification adminNotification = notification(1L, RecipientRole.ADMIN, null, null, false);
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(adminNotification));
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> notificationService.markAsRead(1L));
            assertEquals("A student can only consult their own notifications", ex.getMessage());
        }
    }

    @Test
    void markAllAsReadMarksOnlyUnreadNotificationsInCurrentScope() {
        Notification unread1 = notification(3L, RecipientRole.STUDENT, 1L, null, false);
        Notification read1 = notification(4L, RecipientRole.STUDENT, 1L, null, true);
        Notification unread2 = notification(5L, RecipientRole.STUDENT, 1L, null, false);
        when(notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, 1L))
                .thenReturn(List.of(unread1, read1, unread2));

        UnreadCountResponse response;
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            response = notificationService.markAllAsRead(null);
        }

        assertEquals(0, response.unreadCount());
        assertTrue(unread1.isRead());
        assertNotNull(unread1.getReadAt());
        assertTrue(unread2.isRead());
        assertNotNull(unread2.getReadAt());
        assertEquals(Instant.parse("2026-12-20T10:00:00Z"), read1.getReadAt());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository).saveAll(captor.capture());
        assertEquals(2, captor.getValue().size());
        assertEquals(Instant.parse("2026-12-20T10:00:00Z"), read1.getReadAt());
    }

    @Test
    void markAllAsReadHandlesAdminProfessorScopesAndUnlinkedStudent() {
        Notification adminUnread = notification(1L, RecipientRole.ADMIN, null, null, false);
        when(notificationRepository.findByRecipientRoleOrderByCreatedAtDescIdDesc(RecipientRole.ADMIN))
                .thenReturn(List.of(adminUnread));
        when(notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, 2L))
                .thenReturn(List.of(notification(5L, RecipientRole.STUDENT, 2L, null, true)));
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(2L)).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(0, notificationService.markAllAsRead(null).unreadCount());
            assertTrue(adminUnread.isRead());
            verify(notificationRepository).saveAll(List.of(adminUnread));

            assertEquals(0, notificationService.markAllAsRead(2L).unreadCount());
            verify(notificationRepository).saveAll(List.of());

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(2L));
            assertEquals(0, notificationService.markAllAsRead(null).unreadCount());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            assertThrows(ForbiddenException.class, () -> notificationService.markAllAsRead(null));
        }
    }

    @Test
    void unreadCountUsesRoleScopedQueries() {
        when(notificationRepository.countByRecipientRoleAndReadFalse(RecipientRole.ADMIN)).thenReturn(2L);
        when(notificationRepository.countByRecipientRoleAndStudentIdAndReadFalse(RecipientRole.STUDENT, 2L)).thenReturn(3L);
        when(notificationRepository.countByRecipientRoleAndStudentIdAndReadFalse(RecipientRole.STUDENT, 1L)).thenReturn(1L);
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(2L)).thenReturn(List.of(
                notification(10L, RecipientRole.ADMIN, null, 2L, false),
                notification(11L, RecipientRole.ADMIN, null, 2L, true),
                notification(12L, RecipientRole.ADMIN, null, 2L, false)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(2L, notificationService.unreadCount(null).unreadCount());
            assertEquals(3L, notificationService.unreadCount(2L).unreadCount());

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(2L));
            assertEquals(2L, notificationService.unreadCount(null).unreadCount());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            assertEquals(1L, notificationService.unreadCount(null).unreadCount());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> notificationService.unreadCount(null));
            assertEquals("This student account is not linked to a student profile", ex.getMessage());
        }
    }

    @Test
    void markAsReadReturnsNotFoundForUnknownNotification() {
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> notificationService.markAsRead(999L));
            assertEquals("Notification not found with id 999", ex.getMessage());
        }
        verify(notificationRepository, never()).save(any());
    }
}
