package com.campusflow.attendance.service;

import com.campusflow.attendance.client.AcademicClient;
import com.campusflow.attendance.client.RemoteSessionResponse;
import com.campusflow.attendance.client.RemoteStudentResponse;
import com.campusflow.attendance.client.StudentClient;
import com.campusflow.attendance.dto.AttendanceRequest;
import com.campusflow.attendance.dto.AttendanceResponse;
import com.campusflow.attendance.dto.AttendanceUpdateRequest;
import com.campusflow.attendance.dto.ExcuseRequest;
import com.campusflow.attendance.dto.GroupStatsResponse;
import com.campusflow.attendance.dto.StatsSummaryResponse;
import com.campusflow.attendance.dto.StudentStatsResponse;
import com.campusflow.attendance.dto.SubjectStatsResponse;
import com.campusflow.attendance.entity.Attendance;
import com.campusflow.attendance.entity.AttendanceStatus;
import com.campusflow.attendance.mapper.AttendanceMapper;
import com.campusflow.attendance.repository.AttendanceRepository;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.messaging.EventPublisher;
import com.campusflow.common.security.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final AcademicClient academicClient;
    private final StudentClient studentClient;
    private final EventPublisher eventPublisher;
    private final double thresholdPercent;

    public AttendanceService(AttendanceRepository attendanceRepository,
                             AcademicClient academicClient,
                             StudentClient studentClient,
                             EventPublisher eventPublisher,
                             @Value("${campusflow.attendance.absence-threshold-percent:25}") double thresholdPercent) {
        this.attendanceRepository = attendanceRepository;
        this.academicClient = academicClient;
        this.studentClient = studentClient;
        this.eventPublisher = eventPublisher;
        this.thresholdPercent = thresholdPercent;
    }

    @Transactional
    // Saisie d'une présence par le professeur titulaire : jeton vérifié, séance et étudiant contrôlés via Feign, doublon refusé.
    public AttendanceResponse create(AttendanceRequest request) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (!current.isProfessor()) {
            throw new ForbiddenException("Only a professor can record attendance");
        }
        if (current.professorId() == null) {
            throw new ForbiddenException("This professor account is not linked to a professor profile");
        }
        RemoteSessionResponse session = academicClient.getSession(request.sessionId());
        if (!current.professorId().equals(session.professorId())) {
            throw new ForbiddenException("Professor " + current.professorId()
                    + " is not authorized to record attendance for session " + session.id());
        }
        RemoteStudentResponse student = studentClient.getStudent(request.studentId());
        if (student.groupId() == null || !student.groupId().equals(session.groupId())) {
            throw new BadRequestException("Student " + student.firstName() + " " + student.lastName()
                    + " (id " + student.id() + ") does not belong to the group of session " + session.id());
        }
        if (attendanceRepository.existsByStudentIdAndSessionId(request.studentId(), request.sessionId())) {
            // One record per (student, session): duplicates must be rejected with 409.
            throw new ConflictException("Attendance already recorded for student " + request.studentId()
                    + " and session " + request.sessionId());
        }
        Attendance attendance = Attendance.builder()
                .studentId(student.id())
                .sessionId(session.id())
                .subjectId(session.subjectId())
                .groupId(session.groupId())
                .sessionDate(session.date())
                .status(request.status())
                .note(blankToNull(request.note()))
                .recordedBy(current.professorId())
                .build();
        Attendance saved = attendanceRepository.save(attendance);
        if (saved.getStatus() == AttendanceStatus.ABSENT) {
            // Only an ABSENT record produces a domain event (published after transaction commit).
            publishAttendanceCreated(saved, student, session);
        }
        return AttendanceMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> findAll() {
        return attendanceRepository.findAllByOrderBySessionDateDescIdDesc().stream()
                .map(AttendanceMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    // Contrôle de propriété : étudiant limité à ses présences, professeur à ses propres séances.
    public AttendanceResponse findById(Long id) {
        Attendance attendance = getAttendance(id);
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent()) {
            if (current.studentId() == null || !current.studentId().equals(attendance.getStudentId())) {
                throw new ForbiddenException("A student can only consult their own attendance records");
            }
        } else if (current.isProfessor()) {
            RemoteSessionResponse session = academicClient.getSession(attendance.getSessionId());
            if (current.professorId() == null || !current.professorId().equals(session.professorId())) {
                throw new ForbiddenException("You can only consult attendance records of your own sessions");
            }
        }
        return AttendanceMapper.toResponse(attendance);
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> findByStudent(Long studentId) {
        checkStudentReadAccess(studentId);
        return attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(studentId).stream()
                .map(AttendanceMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> findBySubject(Long subjectId) {
        return attendanceRepository.findBySubjectIdOrderBySessionDateDescIdDesc(subjectId).stream()
                .map(AttendanceMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> findByGroup(Long groupId) {
        return attendanceRepository.findByGroupIdOrderBySessionDateDescIdDesc(groupId).stream()
                .map(AttendanceMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> findBySession(Long sessionId) {
        return attendanceRepository.findBySessionIdOrderByStudentIdAsc(sessionId).stream()
                .map(AttendanceMapper::toResponse)
                .toList();
    }

    @Transactional
    // Seul le professeur de la séance ou un ADMIN peut modifier un statut ; un étudiant est refusé.
    public AttendanceResponse update(Long id, AttendanceUpdateRequest request) {
        Attendance attendance = getAttendance(id);
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent()) {
            throw new ForbiddenException("A student cannot modify their own attendance status");
        }
        if (current.isProfessor()) {
            if (current.professorId() == null) {
                throw new ForbiddenException("This professor account is not linked to a professor profile");
            }
            RemoteSessionResponse session = academicClient.getSession(attendance.getSessionId());
            if (!current.professorId().equals(session.professorId())) {
                throw new ForbiddenException("Only the professor assigned to this session can modify its attendance records");
            }
        }
        AttendanceStatus previous = attendance.getStatus();
        attendance.setStatus(request.status());
        attendance.setNote(blankToNull(request.note()));
        Attendance saved = attendanceRepository.save(attendance);
        if (previous != AttendanceStatus.ABSENT && saved.getStatus() == AttendanceStatus.ABSENT) {
            // Notify only when a record becomes ABSENT (e.g. LATE -> ABSENT); other transitions stay silent.
            publishStatusChangedToAbsent(saved, previous);
        }
        return AttendanceMapper.toResponse(saved);
    }

    @Transactional
    // Marque une absence comme justifiée (EXCUSED) ; opération idempotente appelée par justification-service lors de l'approbation.
    public AttendanceResponse excuse(Long id, ExcuseRequest request) {
        Attendance attendance = getAttendance(id);
        if (attendance.getStatus() == AttendanceStatus.EXCUSED) {
            return AttendanceMapper.toResponse(attendance);
        }
        attendance.setStatus(AttendanceStatus.EXCUSED);
        if (request != null && request.justificationId() != null) {
            attendance.setJustificationId(request.justificationId());
        }
        return AttendanceMapper.toResponse(attendanceRepository.save(attendance));
    }

    @Transactional
    public void delete(Long id) {
        attendanceRepository.delete(getAttendance(id));
    }

    @Transactional(readOnly = true)
    public StudentStatsResponse getStudentStats(Long studentId, LocalDate from, LocalDate to) {
        checkStudentReadAccess(studentId);
        return computeStudentStats(studentId, loadStudentRecords(studentId, from, to));
    }

    @Transactional(readOnly = true)
    public List<StudentStatsResponse> getAtRiskStudents(LocalDate from, LocalDate to) {
        return groupBy(loadRecords(from, to), Attendance::getStudentId).entrySet().stream()
                .map(entry -> computeStudentStats(entry.getKey(), entry.getValue()))
                .filter(StudentStatsResponse::atRisk)
                .sorted(Comparator.comparingDouble(StudentStatsResponse::absenceRate).reversed()
                        .thenComparing(StudentStatsResponse::studentId))
                .toList();
    }

    @Transactional(readOnly = true)
    public StatsSummaryResponse getSummary(LocalDate from, LocalDate to) {
        Counts counts = Counts.of(loadRecords(from, to));
        return new StatsSummaryResponse(counts.total(), counts.present(), counts.late(), counts.absent(),
                counts.excused(), counts.presenceRate(), counts.absenceRate(), counts.justifiedAbsenceRate(), thresholdPercent);
    }

    @Transactional(readOnly = true)
    public List<GroupStatsResponse> getGroupStats(LocalDate from, LocalDate to) {
        return groupBy(loadRecords(from, to), Attendance::getGroupId).entrySet().stream()
                .map(entry -> {
                    Counts c = Counts.of(entry.getValue());
                    return new GroupStatsResponse(entry.getKey(), c.total(), c.present(), c.late(), c.absent(),
                            c.excused(), c.presenceRate(), c.absenceRate(), c.justifiedAbsenceRate());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SubjectStatsResponse> getSubjectStats(LocalDate from, LocalDate to) {
        return groupBy(loadRecords(from, to), Attendance::getSubjectId).entrySet().stream()
                .map(entry -> {
                    Counts c = Counts.of(entry.getValue());
                    return new SubjectStatsResponse(entry.getKey(), c.total(), c.present(), c.late(), c.absent(),
                            c.excused(), c.presenceRate(), c.absenceRate(), c.justifiedAbsenceRate());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StudentStatsResponse> getAllStudentStats(LocalDate from, LocalDate to) {
        return groupBy(loadRecords(from, to), Attendance::getStudentId).entrySet().stream()
                .map(entry -> computeStudentStats(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(StudentStatsResponse::atRisk).reversed()
                        .thenComparing(Comparator.comparingDouble(StudentStatsResponse::absenceRate).reversed())
                        .thenComparing(StudentStatsResponse::studentId))
                .toList();
    }

    // Calcule les taux sur la période ; atRisk est vrai si le taux d'absence injustifiée dépasse le seuil configuré.
    private StudentStatsResponse computeStudentStats(Long studentId, List<Attendance> records) {
        Counts counts = Counts.of(records);
        // absenceRate only counts unjustified ABSENT records; EXCUSED absences are reported separately.
        double absenceRate = counts.absenceRate();
        boolean atRisk = counts.total() > 0 && absenceRate > thresholdPercent;
        return new StudentStatsResponse(studentId, counts.total(), counts.present(), counts.late(), counts.absent(),
                counts.excused(), counts.presenceRate(), absenceRate, counts.justifiedAbsenceRate(), thresholdPercent, atRisk);
    }

    private List<Attendance> loadRecords(LocalDate from, LocalDate to) {
        validateRange(from, to);
        if (from != null && to != null) {
            return attendanceRepository.findBySessionDateBetweenOrderBySessionDateDescIdDesc(from, to);
        }
        if (from != null) {
            return attendanceRepository.findBySessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(from);
        }
        if (to != null) {
            return attendanceRepository.findBySessionDateLessThanEqualOrderBySessionDateDescIdDesc(to);
        }
        return attendanceRepository.findAllByOrderBySessionDateDescIdDesc();
    }

    private List<Attendance> loadStudentRecords(Long studentId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        if (from != null && to != null) {
            return attendanceRepository.findByStudentIdAndSessionDateBetweenOrderBySessionDateDescIdDesc(studentId, from, to);
        }
        if (from != null) {
            return attendanceRepository.findByStudentIdAndSessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(studentId, from);
        }
        if (to != null) {
            return attendanceRepository.findByStudentIdAndSessionDateLessThanEqualOrderBySessionDateDescIdDesc(studentId, to);
        }
        return attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(studentId);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("'from' date must be before or equal to 'to' date");
        }
    }

    private void checkStudentReadAccess(Long studentId) {
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        if (current.isStudent() && (current.studentId() == null || !current.studentId().equals(studentId))) {
            throw new ForbiddenException("A student can only consult their own attendance records");
        }
    }

    // Construit l'événement AttendanceCreatedEvent avec l'état statistique de l'étudiant et le publie après le commit.
    private void publishAttendanceCreated(Attendance saved, RemoteStudentResponse student, RemoteSessionResponse session) {
        StudentStatsResponse stats = computeStudentStats(student.id(), loadStudentRecords(student.id(), null, null));
        AttendanceCreatedEvent event = new AttendanceCreatedEvent(
                UUID.randomUUID().toString(),
                saved.getId(),
                student.id(),
                student.firstName() + " " + student.lastName(),
                session.id(),
                session.title(),
                saved.getSubjectId(),
                saved.getGroupId(),
                saved.getSessionDate(),
                saved.getStatus().name(),
                stats.atRisk(),
                stats.absenceRate(),
                thresholdPercent,
                Instant.now());
        eventPublisher.publishAfterCommit(event);
    }

    // Publie l'événement de changement de statut uniquement pour une transition vers ABSENT ; une erreur d'enrichissement n'interrompt pas la transaction.
    private void publishStatusChangedToAbsent(Attendance saved, AttendanceStatus previous) {
        try {
            RemoteStudentResponse student = studentClient.getStudent(saved.getStudentId());
            RemoteSessionResponse session = academicClient.getSession(saved.getSessionId());
            StudentStatsResponse stats = computeStudentStats(student.id(), loadStudentRecords(student.id(), null, null));
            AttendanceStatusChangedEvent event = new AttendanceStatusChangedEvent(
                    UUID.randomUUID().toString(),
                    saved.getId(),
                    student.id(),
                    student.firstName() + " " + student.lastName(),
                    session.id(),
                    session.title(),
                    saved.getSessionDate(),
                    previous.name(),
                    saved.getStatus().name(),
                    saved.getJustificationId(),
                    stats.atRisk(),
                    stats.absenceRate(),
                    thresholdPercent,
                    Instant.now());
            eventPublisher.publishAfterCommit(event);
        } catch (Exception ex) {
            log.warn("Unable to resolve student/session for absence event (attendance id {}): {}", saved.getId(), ex.getMessage());
        }
    }

    private Attendance getAttendance(Long id) {
        return attendanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Attendance not found with id " + id));
    }

    private Map<Long, List<Attendance>> groupBy(List<Attendance> records, java.util.function.Function<Attendance, Long> classifier) {
        return records.stream().collect(Collectors.groupingBy(classifier, TreeMap::new, Collectors.toList()));
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    // Agrégat des statuts sur une période et calcul arrondi des taux en pourcentage.
    private record Counts(int total, int present, int late, int absent, int excused) {

        // Compte chaque statut puis fournit les taux (présence = PRESENT+LATE, absence = ABSENT, absences justifiées = EXCUSED).
        static Counts of(List<Attendance> records) {
            int present = 0;
            int late = 0;
            int absent = 0;
            int excused = 0;
            for (Attendance record : records) {
                switch (record.getStatus()) {
                    case PRESENT -> present++;
                    case LATE -> late++;
                    case ABSENT -> absent++;
                    case EXCUSED -> excused++;
                }
            }
            return new Counts(records.size(), present, late, absent, excused);
        }

        double presenceRate() {
            return rate(present + late);
        }

        double absenceRate() {
            return rate(absent);
        }

        double justifiedAbsenceRate() {
            return rate(excused);
        }

        private double rate(int value) {
            if (total == 0) {
                return 0.0;
            }
            return Math.round(((double) value * 10_000.0) / total) / 100.0;
        }
    }
}
