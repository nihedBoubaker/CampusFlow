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
import com.campusflow.notification.mapper.NotificationMapper;
import com.campusflow.notification.repository.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public NotificationResponse create(NotificationRequest request) {
        RecipientRole role = parseRole(request.recipientRole());
        NotificationType type = parseType(request.type());
        if (role == RecipientRole.STUDENT && request.studentId() == null) {
            throw new BadRequestException("studentId is required for STUDENT notifications");
        }
        Notification notification = Notification.builder()
                .recipientRole(role)
                .studentId(request.studentId())
                .userId(request.userId())
                .type(type)
                .title(request.title().trim())
                .message(request.message().trim())
                .read(false)
                .build();
        return NotificationMapper.toResponse(notificationRepository.save(notification));
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> findForCurrentUser(Long studentId) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        return resolveScope(current, studentId).stream()
                .map(NotificationMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public NotificationResponse findById(Long id) {
        Notification notification = getNotification(id);
        assertReadable(notification, SecurityUtils.getCurrentUser());
        return NotificationMapper.toResponse(notification);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(Long studentId) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isAdmin()) {
            if (studentId != null) {
                return new UnreadCountResponse(notificationRepository
                        .countByRecipientRoleAndStudentIdAndReadFalse(RecipientRole.STUDENT, studentId));
            }
            return new UnreadCountResponse(notificationRepository.countByRecipientRoleAndReadFalse(RecipientRole.ADMIN));
        }
        if (current.isProfessor()) {
            return new UnreadCountResponse(resolveScope(current, null).stream().filter(n -> !n.isRead()).count());
        }
        Long currentStudentId = requireStudentId(current);
        return new UnreadCountResponse(notificationRepository
                .countByRecipientRoleAndStudentIdAndReadFalse(RecipientRole.STUDENT, currentStudentId));
    }

    @Transactional
    public NotificationResponse markAsRead(Long id) {
        Notification notification = getNotification(id);
        assertReadable(notification, SecurityUtils.getCurrentUser());
        if (!notification.isRead()) {
            notification.setRead(true);
            notification.setReadAt(Instant.now());
            notificationRepository.save(notification);
        }
        return NotificationMapper.toResponse(notification);
    }

    @Transactional
    public UnreadCountResponse markAllAsRead(Long studentId) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        List<Notification> unread = resolveScope(current, studentId).stream()
                .filter(n -> !n.isRead())
                .toList();
        Instant now = Instant.now();
        for (Notification notification : unread) {
            notification.setRead(true);
            notification.setReadAt(now);
        }
        notificationRepository.saveAll(unread);
        return new UnreadCountResponse(0);
    }

    // Détermine le périmètre visible selon le rôle : ADMIN (alertes ADMIN ou un étudiant donné), PROFESSOR (par userId), STUDENT (par studentId).
    private List<Notification> resolveScope(AuthenticatedUser current, Long requestedStudentId) {
        if (current.isAdmin()) {
            if (requestedStudentId != null) {
                return notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, requestedStudentId);
            }
            return notificationRepository.findByRecipientRoleOrderByCreatedAtDescIdDesc(RecipientRole.ADMIN);
        }
        if (current.isProfessor()) {
            return notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(current.userId());
        }
        Long studentId = requireStudentId(current);
        return notificationRepository.findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole.STUDENT, studentId);
    }

    // Contrôle de propriété : une notification n'est lisible que par son destinataire.
    private void assertReadable(Notification notification, AuthenticatedUser current) {
        if (current.isAdmin()) {
            if (notification.getRecipientRole() != RecipientRole.ADMIN) {
                throw new ForbiddenException("This notification is not addressed to administrators");
            }
            return;
        }
        if (current.isProfessor()) {
            if (notification.getUserId() == null || !notification.getUserId().equals(current.userId())) {
                throw new ForbiddenException("You can only consult your own notifications");
            }
            return;
        }
        if (notification.getRecipientRole() != RecipientRole.STUDENT
                || current.studentId() == null
                || !current.studentId().equals(notification.getStudentId())) {
            throw new ForbiddenException("A student can only consult their own notifications");
        }
    }

    private Long requireStudentId(AuthenticatedUser current) {
        if (current.studentId() == null) {
            throw new ForbiddenException("This student account is not linked to a student profile");
        }
        return current.studentId();
    }

    private Notification getNotification(Long id) {
        return notificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found with id " + id));
    }

    private RecipientRole parseRole(String value) {
        try {
            return RecipientRole.valueOf(value.trim().toUpperCase());
        } catch (Exception ex) {
            throw new BadRequestException("Invalid recipientRole '" + value + "'. Allowed values: STUDENT, ADMIN");
        }
    }

    private NotificationType parseType(String value) {
        try {
            return NotificationType.valueOf(value.trim().toUpperCase());
        } catch (Exception ex) {
            throw new BadRequestException("Invalid notification type '" + value + "'. Allowed values: "
                    + String.join(", ", java.util.Arrays.stream(NotificationType.values()).map(Enum::name).toList()));
        }
    }
}
