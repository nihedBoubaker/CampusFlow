package com.campusflow.notification.config;

import com.campusflow.notification.entity.Notification;
import com.campusflow.notification.entity.NotificationType;
import com.campusflow.notification.entity.RecipientRole;
import com.campusflow.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationDataSeeder implements CommandLineRunner {

    private final NotificationRepository notificationRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (notificationRepository.count() > 0) {
            log.info("Notification seed skipped: {} notification(s) already exist", notificationRepository.count());
            return;
        }
        seed(RecipientRole.ADMIN, null, NotificationType.ABSENCE_THRESHOLD_EXCEEDED,
                "Seuil d'absence dépassé",
                "L'étudiant Yassine Benali (id 2) a un taux d'absence injustifiée de 100.0% (seuil autorisé : 25.0%).");
        seed(RecipientRole.ADMIN, null, NotificationType.ABSENCE_THRESHOLD_EXCEEDED,
                "Seuil d'absence dépassé",
                "L'étudiant Lea Bernard (id 5) a un taux d'absence injustifiée de 100.0% (seuil autorisé : 25.0%).");
        seed(RecipientRole.STUDENT, 1L, NotificationType.JUSTIFICATION_APPROVED,
                "Justificatif approuvé",
                "Votre justificatif n°1 a été approuvé. L'absence du 2026-12-18 a été marquée comme justifiée (EXCUSED).");
        seed(RecipientRole.STUDENT, 2L, NotificationType.ABSENCE_RECORDED,
                "Absence enregistrée",
                "Une absence a été enregistrée pour Yassine Benali lors de la séance 'Seance 1 - Spring Boot Fundamentals' du 2026-12-14.");
        seed(RecipientRole.STUDENT, 2L, NotificationType.ABSENCE_RECORDED,
                "Absence enregistrée",
                "Une absence a été enregistrée pour Yassine Benali lors de la séance 'Seance 1 - Reseaux et Securite' du 2026-12-18.");
        seed(RecipientRole.STUDENT, 5L, NotificationType.ABSENCE_RECORDED,
                "Absence enregistrée",
                "Une absence a été enregistrée pour Lea Bernard lors de la séance 'Seance 1 - Bases de donnees avancees' du 2026-12-15.");
        log.info("Notification seed completed: {} notifications created (ids 1-6)", notificationRepository.count());
    }

    private void seed(RecipientRole role, Long studentId, NotificationType type, String title, String message) {
        Notification notification = Notification.builder()
                .recipientRole(role)
                .studentId(studentId)
                .type(type)
                .title(title)
                .message(message)
                .read(false)
                .build();
        notificationRepository.save(notification);
    }
}
