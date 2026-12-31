package com.campusflow.notification.repository;

import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.RecipientRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByRecipientRoleOrderByCreatedAtDescIdDesc(RecipientRole recipientRole);

    List<Notification> findByRecipientRoleAndStudentIdOrderByCreatedAtDescIdDesc(RecipientRole recipientRole, Long studentId);

    List<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    long countByRecipientRoleAndReadFalse(RecipientRole recipientRole);

    long countByRecipientRoleAndStudentIdAndReadFalse(RecipientRole recipientRole, Long studentId);

    boolean existsByEventId(String eventId);
}
