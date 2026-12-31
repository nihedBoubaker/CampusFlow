package com.campusflow.justification.config;

import com.campusflow.justification.entity.HistoryAction;
import com.campusflow.justification.entity.Justification;
import com.campusflow.justification.entity.JustificationHistory;
import com.campusflow.justification.entity.JustificationStatus;
import com.campusflow.justification.repository.JustificationHistoryRepository;
import com.campusflow.justification.repository.JustificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

@Component
@RequiredArgsConstructor
@Slf4j
public class JustificationDataSeeder implements CommandLineRunner {

    private final JustificationRepository justificationRepository;
    private final JustificationHistoryRepository historyRepository;

    @Override
    @Transactional
    public void run(String... args) {
        if (justificationRepository.count() > 0) {
            log.info("Justification seed skipped: {} justification(s) already exist", justificationRepository.count());
            return;
        }
        // Justification 1: Alice Dupont (student 1, user 4) for attendance 9 (ABSENT -> EXCUSED) - already APPROVED by admin (user 1)
        byte[] pdf = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 100]/Contents 4 0 R>>endobj\n4 0 obj<</Length 44>>stream\nBT /F1 12 Tf 20 50 Td (Certificat medical) Tj ET\nendstream endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n"
                .getBytes(StandardCharsets.US_ASCII);
        Justification approved = justificationRepository.save(Justification.builder()
                .attendanceId(9L)
                .studentId(1L)
                .reason("Rendez-vous médical avec certificat du médecin")
                .fileName("certificat-medical.pdf")
                .contentType("application/pdf")
                .fileSize(pdf.length)
                .fileData(pdf)
                .status(JustificationStatus.APPROVED)
                .reviewedBy(1L)
                .reviewedAt(Instant.now())
                .build());
        historyRepository.save(JustificationHistory.builder()
                .justificationId(approved.getId())
                .action(HistoryAction.SUBMITTED)
                .performedBy(4L)
                .comment("Justificatif soumis : Rendez-vous médical avec certificat du médecin")
                .build());
        historyRepository.save(JustificationHistory.builder()
                .justificationId(approved.getId())
                .action(HistoryAction.APPROVED)
                .performedBy(1L)
                .comment("Justification approuvée, absence marquée comme justifiée (EXCUSED)")
                .build());

        // Justification 2: Lea Bernard (student 5, user 8) for attendance 8 (ABSENT) - PENDING
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=");
        Justification pending = justificationRepository.save(Justification.builder()
                .attendanceId(8L)
                .studentId(5L)
                .reason("Convocation administrative transmise par courrier")
                .fileName("convocation.png")
                .contentType("image/png")
                .fileSize(png.length)
                .fileData(png)
                .status(JustificationStatus.PENDING)
                .build());
        historyRepository.save(JustificationHistory.builder()
                .justificationId(pending.getId())
                .action(HistoryAction.SUBMITTED)
                .performedBy(8L)
                .comment("Justificatif soumis : Convocation administrative transmise par courrier")
                .build());
        log.info("Justification seed completed: {} justifications, {} history entries (justification ids 1-2)",
                justificationRepository.count(), historyRepository.count());
    }
}
