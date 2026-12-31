package com.campusflow.justification.service;

import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.messaging.EventPublisher;
import com.campusflow.common.security.SecurityUtils;
import com.campusflow.justification.client.AttendanceClient;
import com.campusflow.justification.client.ExcuseRequest;
import com.campusflow.justification.client.RemoteAttendanceResponse;
import com.campusflow.justification.dto.JustificationDecisionRequest;
import com.campusflow.justification.dto.JustificationFile;
import com.campusflow.justification.dto.JustificationHistoryResponse;
import com.campusflow.justification.dto.JustificationResponse;
import com.campusflow.justification.entity.HistoryAction;
import com.campusflow.justification.entity.Justification;
import com.campusflow.justification.entity.JustificationHistory;
import com.campusflow.justification.entity.JustificationStatus;
import com.campusflow.justification.mapper.JustificationMapper;
import com.campusflow.justification.repository.JustificationHistoryRepository;
import com.campusflow.justification.repository.JustificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class JustificationService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("application/pdf", "image/png", "image/jpeg", "image/jpg");

    private final JustificationRepository justificationRepository;
    private final JustificationHistoryRepository historyRepository;
    private final AttendanceClient attendanceClient;
    private final EventPublisher eventPublisher;

    public JustificationService(JustificationRepository justificationRepository,
                                JustificationHistoryRepository historyRepository,
                                AttendanceClient attendanceClient,
                                EventPublisher eventPublisher) {
        this.justificationRepository = justificationRepository;
        this.historyRepository = historyRepository;
        this.attendanceClient = attendanceClient;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    // Dépôt d'un justificatif par un étudiant : fichier validé (PDF/PNG/JPEG, 5 Mo max), absence vérifiée via attendance-service.
    public JustificationResponse submit(Long attendanceId, String reason, MultipartFile file) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (!current.isStudent()) {
            throw new ForbiddenException("Only a student can submit a justification");
        }
        if (current.studentId() == null) {
            throw new ForbiddenException("This student account is not linked to a student profile");
        }
        validateFile(file);
        RemoteAttendanceResponse attendance = attendanceClient.getAttendance(attendanceId);
        if (!current.studentId().equals(attendance.studentId())) {
            throw new ForbiddenException("A student can only submit a justification for their own absences");
        }
        if (!"ABSENT".equalsIgnoreCase(attendance.status()) && !"LATE".equalsIgnoreCase(attendance.status())) {
            throw new BadRequestException("Only ABSENT or LATE attendance records can be justified (current status: "
                    + attendance.status() + ")");
        }
        if (justificationRepository.existsByAttendanceIdAndStatus(attendanceId, JustificationStatus.PENDING)) {
            throw new ConflictException("A justification is already pending for attendance " + attendanceId);
        }
        Justification justification;
        try {
            justification = Justification.builder()
                    .attendanceId(attendanceId)
                    .studentId(current.studentId())
                    .reason(blankToNull(reason))
                    .fileName(resolveFileName(file))
                    .contentType(file.getContentType())
                    .fileSize(file.getSize())
                    .fileData(file.getBytes())
                    .status(JustificationStatus.PENDING)
                    .build();
        } catch (IOException ex) {
            throw new BadRequestException("Unable to read the uploaded file: " + ex.getMessage());
        }
        Justification saved = justificationRepository.save(justification);
        addHistory(saved.getId(), HistoryAction.SUBMITTED, current.userId(),
                saved.getReason() == null ? "Justificatif soumis" : "Justificatif soumis : " + saved.getReason());
        return JustificationMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<JustificationResponse> findAll(JustificationStatus status, Long studentId) {
        List<Justification> results;
        if (studentId != null && status != null) {
            results = justificationRepository.findByStudentIdAndStatusOrderByCreatedAtDescIdDesc(studentId, status);
        } else if (studentId != null) {
            results = justificationRepository.findByStudentIdOrderByCreatedAtDescIdDesc(studentId);
        } else if (status != null) {
            results = justificationRepository.findByStatusOrderByCreatedAtDescIdDesc(status);
        } else {
            results = justificationRepository.findAllByOrderByCreatedAtDescIdDesc();
        }
        return results.stream().map(JustificationMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<JustificationResponse> findByStudent(Long studentId) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent() && (current.studentId() == null || !current.studentId().equals(studentId))) {
            throw new ForbiddenException("A student can only consult their own justifications");
        }
        return justificationRepository.findByStudentIdOrderByCreatedAtDescIdDesc(studentId).stream()
                .map(JustificationMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public JustificationResponse findById(Long id) {
        Justification justification = getReadableJustification(id);
        return JustificationMapper.toResponse(justification);
    }

    @Transactional(readOnly = true)
    public JustificationFile downloadFile(Long id) {
        Justification justification = getReadableJustification(id);
        return new JustificationFile(justification.getFileName(), justification.getContentType(), justification.getFileData());
    }

    @Transactional(readOnly = true)
    public List<JustificationHistoryResponse> findHistory(Long id) {
        getReadableJustification(id);
        return historyRepository.findByJustificationIdOrderByCreatedAtAscIdAsc(id).stream()
                .map(JustificationMapper::toHistoryResponse)
                .toList();
    }

    @Transactional
    // Approbation ADMIN : appelle attendance-service (PUT /excuse) puis passe le justificatif en APPROVED et publie l'événement de décision.
    public JustificationResponse approve(Long id) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        Justification justification = getJustification(id);
        assertPending(justification);
        // Approval excuses the related absence through OpenFeign (attendance-service) and moves the
        // justification from PENDING to APPROVED; the notification event is sent after commit.
        attendanceClient.excuse(justification.getAttendanceId(), new ExcuseRequest(justification.getId()));
        justification.setStatus(JustificationStatus.APPROVED);
        justification.setReviewedBy(current.userId());
        justification.setReviewedAt(Instant.now());
        justification.setRejectionReason(null);
        Justification saved = justificationRepository.save(justification);
        addHistory(saved.getId(), HistoryAction.APPROVED, current.userId(),
                "Justification approuvée, absence marquée comme justifiée (EXCUSED)");
        publishDecision(saved, JustificationDecision.APPROVED, null);
        return JustificationMapper.toResponse(saved);
    }

    @Transactional
    // Rejet ADMIN motivé : aucun changement de statut côté attendance, événement de décision publié après commit.
    public JustificationResponse reject(Long id, JustificationDecisionRequest request) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        Justification justification = getJustification(id);
        assertPending(justification);
        // Rejection requires a reason (validated on the request) and leaves the attendance status unchanged.
        String rejectionReason = request.rejectionReason().trim();
        justification.setStatus(JustificationStatus.REJECTED);
        justification.setReviewedBy(current.userId());
        justification.setReviewedAt(Instant.now());
        justification.setRejectionReason(rejectionReason);
        Justification saved = justificationRepository.save(justification);
        addHistory(saved.getId(), HistoryAction.REJECTED, current.userId(), "Justification rejetée : " + rejectionReason);
        publishDecision(saved, JustificationDecision.REJECTED, rejectionReason);
        return JustificationMapper.toResponse(saved);
    }

    // Contrôle taille, type MIME et contenu du fichier justificatif avant stockage.
    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("A justification file is required (PDF, PNG or JPEG)");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BadRequestException("The justification file must not exceed 5 MB");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Unsupported file type '" + contentType
                    + "'. Allowed types: application/pdf, image/png, image/jpeg");
        }
    }

    // Nettoie le nom du fichier fourni par le client (suppression des chemins, longueur limitée à 255 caractères).
    private String resolveFileName(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return "justification";
        }
        String cleaned = original.replace('\\', '/');
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) {
            cleaned = cleaned.substring(slash + 1);
        }
        return cleaned.length() > 255 ? cleaned.substring(cleaned.length() - 255) : cleaned;
    }

    private void assertPending(Justification justification) {
        if (justification.getStatus() != JustificationStatus.PENDING) {
            throw new ConflictException("Justification " + justification.getId()
                    + " has already been processed (status: " + justification.getStatus() + ")");
        }
    }

    private void addHistory(Long justificationId, HistoryAction action, Long performedBy, String comment) {
        historyRepository.save(JustificationHistory.builder()
                .justificationId(justificationId)
                .action(action)
                .performedBy(performedBy)
                .comment(comment)
                .build());
    }

    // Événement JustificationDecidedEvent consommé par notification-service pour informer l'étudiant.
    private void publishDecision(Justification saved, JustificationDecision decision, String rejectionReason) {
        JustificationDecidedEvent event = new JustificationDecidedEvent(
                UUID.randomUUID().toString(),
                saved.getId(),
                saved.getAttendanceId(),
                saved.getStudentId(),
                decision,
                rejectionReason,
                Instant.now());
        eventPublisher.publishAfterCommit(event);
    }

    // Contrôle d'accès : un étudiant ne voit que ses justificatifs, les professeurs n'y ont pas accès.
    private Justification getReadableJustification(Long id) {
        Justification justification = getJustification(id);
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent()) {
            if (current.studentId() == null || !current.studentId().equals(justification.getStudentId())) {
                throw new ForbiddenException("A student can only consult their own justifications");
            }
        } else if (current.isProfessor()) {
            throw new ForbiddenException("Professors are not allowed to consult justifications");
        }
        return justification;
    }

    private Justification getJustification(Long id) {
        return justificationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Justification not found with id " + id));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
