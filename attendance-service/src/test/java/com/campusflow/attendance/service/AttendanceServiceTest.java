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
import com.campusflow.attendance.repository.AttendanceRepository;
import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.EventTopology;
import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ForbiddenException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.messaging.EventPublisher;
import com.campusflow.common.security.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    private static final LocalDate DATE = LocalDate.of(2027, 1, 15);

    @Mock
    private AttendanceRepository attendanceRepository;
    @Mock
    private AcademicClient academicClient;
    @Mock
    private StudentClient studentClient;
    @Mock
    private EventPublisher eventPublisher;
    private AttendanceService attendanceService;

    @BeforeEach
    void setUp() {
        attendanceService = new AttendanceService(attendanceRepository, academicClient, studentClient, eventPublisher, 25.0);
    }

    private AuthenticatedUser admin() {
        return new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null);
    }

    private AuthenticatedUser professor(long professorId) {
        return new AuthenticatedUser(2L, "prof@campusflow.com", "PROFESSOR", null, professorId);
    }

    private AuthenticatedUser student(long studentId) {
        return new AuthenticatedUser(4L, "student@campusflow.com", "STUDENT", studentId, null);
    }

    private RemoteSessionResponse session(long id, long professorId, long groupId, long subjectId, String title) {
        return new RemoteSessionResponse(id, title, subjectId, "SPRING", "Java EE & Spring Boot", groupId, "L2-INFO-A",
                professorId, "A101", DATE, LocalTime.of(8, 0), LocalTime.of(10, 0));
    }

    private RemoteStudentResponse studentProfile(long id, String firstName, String lastName, Long groupId) {
        return new RemoteStudentResponse(id, "ETU0" + id, firstName, lastName, "student" + id + "@campusflow.com",
                "+33601020304", LocalDate.of(2004, 3, 12), groupId);
    }

    private Attendance record(Long id, long studentId, long sessionId, long subjectId, long groupId,
                              LocalDate date, AttendanceStatus status) {
        return Attendance.builder()
                .id(id)
                .studentId(studentId)
                .sessionId(sessionId)
                .subjectId(subjectId)
                .groupId(groupId)
                .sessionDate(date)
                .status(status)
                .recordedBy(1L)
                .build();
    }

    private Attendance record(Long id, long studentId, AttendanceStatus status) {
        return record(id, studentId, 1L, 1L, 1L, DATE, status);
    }

    @Test
    void createRejectsNonProfessorAndUnlinkedProfessor() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            ForbiddenException adminEx = assertThrows(ForbiddenException.class,
                    () -> attendanceService.create(new AttendanceRequest(1L, 1L, AttendanceStatus.PRESENT, null)));
            assertEquals("Only a professor can record attendance", adminEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            assertThrows(ForbiddenException.class,
                    () -> attendanceService.create(new AttendanceRequest(1L, 1L, AttendanceStatus.PRESENT, null)));

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(2L, "prof@campusflow.com", "PROFESSOR", null, null));
            ForbiddenException unlinkedEx = assertThrows(ForbiddenException.class,
                    () -> attendanceService.create(new AttendanceRequest(1L, 1L, AttendanceStatus.PRESENT, null)));
            assertEquals("This professor account is not linked to a professor profile", unlinkedEx.getMessage());
        }
        verifyNoInteractions(academicClient, studentClient, attendanceRepository, eventPublisher);
    }

    @Test
    void createRejectsProfessorNotAssignedToSession() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 2L, 1L, 1L, "Seance 5"));

            ForbiddenException ex = assertThrows(ForbiddenException.class,
                    () -> attendanceService.create(new AttendanceRequest(10L, 5L, AttendanceStatus.PRESENT, null)));

            assertEquals("Professor 1 is not authorized to record attendance for session 5", ex.getMessage());
        }
        verifyNoInteractions(studentClient);
        verify(attendanceRepository, never()).save(any());
    }

    @Test
    void createRejectsStudentOutsideSessionGroup() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 2L));

            BadRequestException ex = assertThrows(BadRequestException.class,
                    () -> attendanceService.create(new AttendanceRequest(20L, 5L, AttendanceStatus.PRESENT, null)));
            assertEquals("Student Bob Martin (id 20) does not belong to the group of session 5", ex.getMessage());

            when(studentClient.getStudent(21L)).thenReturn(studentProfile(21L, "No", "Group", null));
            BadRequestException noGroup = assertThrows(BadRequestException.class,
                    () -> attendanceService.create(new AttendanceRequest(21L, 5L, AttendanceStatus.PRESENT, null)));
            assertEquals("Student No Group (id 21) does not belong to the group of session 5", noGroup.getMessage());
        }
        verify(attendanceRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void createRejectsDuplicateAttendance() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 1L));
            when(attendanceRepository.existsByStudentIdAndSessionId(20L, 5L)).thenReturn(true);

            ConflictException ex = assertThrows(ConflictException.class,
                    () -> attendanceService.create(new AttendanceRequest(20L, 5L, AttendanceStatus.PRESENT, null)));
            assertEquals("Attendance already recorded for student 20 and session 5", ex.getMessage());
        }
        verify(attendanceRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void createPresentSnapshotsSessionDataAndSendsNoNotification() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 1L));
            when(attendanceRepository.existsByStudentIdAndSessionId(20L, 5L)).thenReturn(false);
            when(attendanceRepository.save(any(Attendance.class))).thenAnswer(invocation -> {
                Attendance saved = invocation.getArgument(0);
                saved.setId(12L);
                return saved;
            });

            AttendanceResponse response = attendanceService.create(
                    new AttendanceRequest(20L, 5L, AttendanceStatus.PRESENT, "  Arrive a l'heure  "));

            assertEquals(12L, response.id());
            assertEquals(20L, response.studentId());
            assertEquals(5L, response.sessionId());
            assertEquals(1L, response.subjectId());
            assertEquals(1L, response.groupId());
            assertEquals(DATE, response.sessionDate());
            assertEquals(AttendanceStatus.PRESENT, response.status());
            assertEquals("Arrive a l'heure", response.note());
            assertEquals(1L, response.recordedBy());
            assertNull(response.justificationId());
        }
        verifyNoInteractions(eventPublisher);
        verify(attendanceRepository, never()).findByStudentIdOrderBySessionDateDescIdDesc(anyLong());
    }

    @Test
    void createAbsentPublishesAttendanceCreatedEventWithThresholdAlert() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 1L));
            when(attendanceRepository.existsByStudentIdAndSessionId(20L, 5L)).thenReturn(false);
            when(attendanceRepository.save(any(Attendance.class))).thenAnswer(invocation -> {
                Attendance saved = invocation.getArgument(0);
                saved.setId(12L);
                return saved;
            });
            when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(20L)).thenReturn(List.of(
                    record(12L, 20L, AttendanceStatus.ABSENT),
                    record(11L, 20L, AttendanceStatus.ABSENT),
                    record(10L, 20L, AttendanceStatus.PRESENT),
                    record(9L, 20L, AttendanceStatus.PRESENT),
                    record(8L, 20L, AttendanceStatus.PRESENT)));

            AttendanceResponse response = attendanceService.create(
                    new AttendanceRequest(20L, 5L, AttendanceStatus.ABSENT, "  "));

            assertEquals(AttendanceStatus.ABSENT, response.status());
            assertNull(response.note());

            ArgumentCaptor<AttendanceCreatedEvent> captor = ArgumentCaptor.forClass(AttendanceCreatedEvent.class);
            verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());

            AttendanceCreatedEvent event = captor.getValue();
            assertNotNull(event.eventId());
            assertEquals(EventTopology.ATTENDANCE_CREATED_ROUTING_KEY, event.routingKey());
            assertEquals("attendance.created", event.routingKey());
            assertEquals(12L, event.attendanceId());
            assertEquals(20L, event.studentId());
            assertEquals("Bob Martin", event.studentName());
            assertEquals(5L, event.sessionId());
            assertEquals("Seance 5", event.sessionTitle());
            assertEquals(1L, event.subjectId());
            assertEquals(1L, event.groupId());
            assertEquals(DATE, event.sessionDate());
            assertEquals("ABSENT", event.status());
            assertTrue(event.atRisk());
            assertEquals(40.0, event.absenceRate());
            assertEquals(25.0, event.thresholdPercent());
            assertNotNull(event.occurredAt());
        }
    }

    @Test
    void createAbsentBelowOrAtThresholdPublishesEventWithoutRiskFlag() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 1L));
            when(attendanceRepository.existsByStudentIdAndSessionId(20L, 5L)).thenReturn(false);
            when(attendanceRepository.save(any(Attendance.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(20L)).thenReturn(List.of(
                    record(12L, 20L, AttendanceStatus.ABSENT),
                    record(10L, 20L, AttendanceStatus.PRESENT),
                    record(9L, 20L, AttendanceStatus.PRESENT),
                    record(8L, 20L, AttendanceStatus.PRESENT)));

            attendanceService.create(new AttendanceRequest(20L, 5L, AttendanceStatus.ABSENT, null));
        }
        ArgumentCaptor<AttendanceCreatedEvent> captor = ArgumentCaptor.forClass(AttendanceCreatedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        assertFalse(captor.getValue().atRisk());
        assertEquals(25.0, captor.getValue().absenceRate());
        assertEquals(25.0, captor.getValue().thresholdPercent());
    }

    @Test
    void createAbsentWithEmptyStatHistoryPublishesEventNotAtRisk() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            when(academicClient.getSession(5L)).thenReturn(session(5L, 1L, 1L, 1L, "Seance 5"));
            when(studentClient.getStudent(20L)).thenReturn(studentProfile(20L, "Bob", "Martin", 1L));
            when(attendanceRepository.existsByStudentIdAndSessionId(20L, 5L)).thenReturn(false);
            when(attendanceRepository.save(any(Attendance.class))).thenAnswer(invocation -> {
                Attendance saved = invocation.getArgument(0);
                saved.setId(12L);
                return saved;
            });
            when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(20L)).thenReturn(List.of());

            AttendanceResponse response = attendanceService.create(
                    new AttendanceRequest(20L, 5L, AttendanceStatus.ABSENT, null));

            assertEquals(12L, response.id());
            assertEquals(AttendanceStatus.ABSENT, response.status());
        }
        ArgumentCaptor<AttendanceCreatedEvent> captor = ArgumentCaptor.forClass(AttendanceCreatedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        assertFalse(captor.getValue().atRisk());
        assertEquals(0.0, captor.getValue().absenceRate());
    }

    @Test
    void findAllReturnsRecordsInRepositoryOrder() {
        when(attendanceRepository.findAllByOrderBySessionDateDescIdDesc()).thenReturn(List.of(
                record(11L, 3L, AttendanceStatus.PRESENT),
                record(2L, 2L, AttendanceStatus.ABSENT)));

        List<AttendanceResponse> responses = attendanceService.findAll();

        assertEquals(2, responses.size());
        assertEquals(11L, responses.get(0).id());
        assertEquals(2L, responses.get(1).id());
    }

    @Test
    void findByIdEnforcesStudentAndProfessorOwnership() {
        Attendance own = record(1L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.PRESENT);
        when(attendanceRepository.findById(1L)).thenReturn(Optional.of(own));
        when(attendanceRepository.findById(999L)).thenReturn(Optional.empty());
        when(academicClient.getSession(1L)).thenReturn(session(1L, 1L, 1L, 1L, "Seance 1"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            assertEquals(1L, attendanceService.findById(1L).id());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2L));
            ForbiddenException studentEx = assertThrows(ForbiddenException.class, () -> attendanceService.findById(1L));
            assertEquals("A student can only consult their own attendance records", studentEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@c.com", "STUDENT", null, null));
            assertThrows(ForbiddenException.class, () -> attendanceService.findById(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            assertEquals(1L, attendanceService.findById(1L).id());

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(2L));
            ForbiddenException profEx = assertThrows(ForbiddenException.class, () -> attendanceService.findById(1L));
            assertEquals("You can only consult attendance records of your own sessions", profEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(3L, "p@c.com", "PROFESSOR", null, null));
            assertThrows(ForbiddenException.class, () -> attendanceService.findById(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(1L, attendanceService.findById(1L).id());

            ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                    () -> attendanceService.findById(999L));
            assertEquals("Attendance not found with id 999", notFound.getMessage());
        }
    }

    @Test
    void findByStudentChecksReadAccessAndQueriesRepository() {
        when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(1L)).thenReturn(List.of(
                record(9L, 1L, 4L, 3L, 1L, LocalDate.of(2026, 12, 18), AttendanceStatus.EXCUSED),
                record(4L, 1L, 2L, 1L, 1L, LocalDate.of(2026, 12, 16), AttendanceStatus.PRESENT)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            List<AttendanceResponse> own = attendanceService.findByStudent(1L);
            assertEquals(2, own.size());
            assertEquals(9L, own.get(0).id());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2L));
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> attendanceService.findByStudent(1L));
            assertEquals("A student can only consult their own attendance records", ex.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(2, attendanceService.findByStudent(1L).size());
        }
        verify(attendanceRepository, times(2)).findByStudentIdOrderBySessionDateDescIdDesc(1L);
    }

    @Test
    void findBySubjectGroupAndSessionDelegateToRepository() {
        when(attendanceRepository.findBySubjectIdOrderBySessionDateDescIdDesc(1L)).thenReturn(List.of(
                record(1L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.PRESENT)));
        when(attendanceRepository.findByGroupIdOrderBySessionDateDescIdDesc(2L)).thenReturn(List.of(
                record(7L, 4L, 3L, 2L, 2L, DATE, AttendanceStatus.PRESENT),
                record(8L, 5L, 3L, 2L, 2L, DATE, AttendanceStatus.ABSENT)));
        when(attendanceRepository.findBySessionIdOrderByStudentIdAsc(3L)).thenReturn(List.of(
                record(7L, 4L, 3L, 2L, 2L, DATE, AttendanceStatus.PRESENT),
                record(8L, 5L, 3L, 2L, 2L, DATE, AttendanceStatus.ABSENT)));

        assertEquals(1, attendanceService.findBySubject(1L).size());
        List<AttendanceResponse> byGroup = attendanceService.findByGroup(2L);
        assertEquals(2, byGroup.size());
        assertEquals(4L, byGroup.get(0).studentId());
        assertEquals(2, attendanceService.findBySession(3L).size());
    }

    @Test
    void updateRejectsStudentAndProfessorOfAnotherSession() {
        Attendance existing = record(1L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.PRESENT);
        when(attendanceRepository.findById(1L)).thenReturn(Optional.of(existing));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            ForbiddenException studentEx = assertThrows(ForbiddenException.class,
                    () -> attendanceService.update(1L, new AttendanceUpdateRequest(AttendanceStatus.ABSENT, null)));
            assertEquals("A student cannot modify their own attendance status", studentEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(3L, "p@c.com", "PROFESSOR", null, null));
            ForbiddenException unlinkedEx = assertThrows(ForbiddenException.class,
                    () -> attendanceService.update(1L, new AttendanceUpdateRequest(AttendanceStatus.ABSENT, null)));
            assertEquals("This professor account is not linked to a professor profile", unlinkedEx.getMessage());

            when(academicClient.getSession(1L)).thenReturn(session(1L, 2L, 1L, 1L, "Seance 1"));
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            ForbiddenException profEx = assertThrows(ForbiddenException.class,
                    () -> attendanceService.update(1L, new AttendanceUpdateRequest(AttendanceStatus.ABSENT, null)));
            assertEquals("Only the professor assigned to this session can modify its attendance records", profEx.getMessage());
        }
        verify(attendanceRepository, never()).save(any());
        verifyNoInteractions(eventPublisher, studentClient);
    }

    @Test
    void updateByAssignedProfessorPublishesStatusChangedEventWhenBecomingAbsent() {
        Attendance existing = record(1L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.PRESENT);
        when(attendanceRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(academicClient.getSession(1L)).thenReturn(session(1L, 1L, 1L, 1L, "Seance 1"));
        when(attendanceRepository.save(existing)).thenReturn(existing);
        when(studentClient.getStudent(1L)).thenReturn(studentProfile(1L, "Alice", "Dupont", 1L));
        when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(1L)).thenReturn(List.of(
                record(1L, 1L, AttendanceStatus.ABSENT),
                record(4L, 1L, AttendanceStatus.PRESENT),
                record(9L, 1L, AttendanceStatus.EXCUSED)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            AttendanceResponse response = attendanceService.update(1L,
                    new AttendanceUpdateRequest(AttendanceStatus.ABSENT, " Absence constatee "));
            assertEquals(AttendanceStatus.ABSENT, response.status());
            assertEquals("Absence constatee", response.note());
        }

        ArgumentCaptor<AttendanceStatusChangedEvent> captor = ArgumentCaptor.forClass(AttendanceStatusChangedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        AttendanceStatusChangedEvent event = captor.getValue();
        assertNotNull(event.eventId());
        assertEquals(EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY, event.routingKey());
        assertEquals("attendance.status.changed", event.routingKey());
        assertEquals(1L, event.attendanceId());
        assertEquals(1L, event.studentId());
        assertEquals("Alice Dupont", event.studentName());
        assertEquals(1L, event.sessionId());
        assertEquals("Seance 1", event.sessionTitle());
        assertEquals(DATE, event.sessionDate());
        assertEquals("PRESENT", event.previousStatus());
        assertEquals("ABSENT", event.newStatus());
        assertNull(event.justificationId());
        assertTrue(event.atRisk());
        assertEquals(33.33, event.absenceRate());
        assertEquals(25.0, event.thresholdPercent());
        assertNotNull(event.occurredAt());
    }

    @Test
    void updateFromAbsentToOtherStatusSendsNoNotification() {
        Attendance existing = record(2L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.ABSENT);
        existing.setNote("old");
        when(attendanceRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(attendanceRepository.save(existing)).thenReturn(existing);
        when(academicClient.getSession(1L)).thenReturn(session(1L, 1L, 1L, 1L, "Seance 1"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(professor(1L));
            AttendanceResponse response = attendanceService.update(2L,
                    new AttendanceUpdateRequest(AttendanceStatus.EXCUSED, null));
            assertEquals(AttendanceStatus.EXCUSED, response.status());
            assertNull(response.note());
        }
        verifyNoInteractions(eventPublisher, studentClient);
    }

    @Test
    void updateToAbsentAsAdminSwallowsUnreachableEnrichmentServices() {
        Attendance existing = record(2L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.LATE);
        when(attendanceRepository.findById(2L)).thenReturn(Optional.of(existing));
        when(attendanceRepository.save(existing)).thenReturn(existing);
        when(studentClient.getStudent(1L)).thenThrow(new RuntimeException("student-service down"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            AttendanceResponse response = attendanceService.update(2L,
                    new AttendanceUpdateRequest(AttendanceStatus.ABSENT, "late to absent"));
            assertEquals(AttendanceStatus.ABSENT, response.status());
            assertEquals("late to absent", response.note());
        }
        verifyNoInteractions(eventPublisher, academicClient);
    }

    @Test
    void updateRejectsUnknownAttendance() {
        when(attendanceRepository.findById(999L)).thenReturn(Optional.empty());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> attendanceService.update(999L, new AttendanceUpdateRequest(AttendanceStatus.PRESENT, null)));
        assertEquals("Attendance not found with id 999", ex.getMessage());
    }

    @Test
    void excuseMarksAbsenceAsExcusedWithJustificationAndIsIdempotent() {
        Attendance absent = record(8L, 5L, 3L, 2L, 2L, DATE, AttendanceStatus.ABSENT);
        when(attendanceRepository.findById(8L)).thenReturn(Optional.of(absent));
        when(attendanceRepository.save(absent)).thenReturn(absent);

        AttendanceResponse excused = attendanceService.excuse(8L, new ExcuseRequest(42L));
        assertEquals(AttendanceStatus.EXCUSED, excused.status());
        assertEquals(42L, excused.justificationId());
        verify(attendanceRepository, times(1)).save(absent);

        AttendanceResponse again = attendanceService.excuse(8L, new ExcuseRequest(99L));
        assertEquals(AttendanceStatus.EXCUSED, again.status());
        assertEquals(42L, again.justificationId());
        verify(attendanceRepository, times(1)).save(absent);

        AttendanceResponse withoutRequest = attendanceService.excuse(8L, null);
        assertEquals(42L, withoutRequest.justificationId());
    }

    @Test
    void excuseRejectsUnknownAttendanceAndAllowsNullJustificationOnFreshAbsence() {
        Attendance absent = record(10L, 2L, 4L, 3L, 1L, DATE, AttendanceStatus.ABSENT);
        when(attendanceRepository.findById(10L)).thenReturn(Optional.of(absent));
        when(attendanceRepository.save(absent)).thenReturn(absent);
        when(attendanceRepository.findById(999L)).thenReturn(Optional.empty());

        AttendanceResponse response = attendanceService.excuse(10L, null);
        assertEquals(AttendanceStatus.EXCUSED, response.status());
        assertNull(response.justificationId());

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class,
                () -> attendanceService.excuse(999L, new ExcuseRequest(1L)));
        assertEquals("Attendance not found with id 999", ex.getMessage());
    }

    @Test
    void deleteRemovesAttendanceAndRejectsUnknownId() {
        Attendance existing = record(1L, 1L, AttendanceStatus.PRESENT);
        when(attendanceRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(attendanceRepository.findById(404L)).thenReturn(Optional.empty());

        attendanceService.delete(1L);
        verify(attendanceRepository).delete(existing);

        ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> attendanceService.delete(404L));
        assertEquals("Attendance not found with id 404", ex.getMessage());
    }

    @Test
    void getStudentStatsComputesRatesAndAtRiskFlag() {
        when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(1L)).thenReturn(List.of(
                record(1L, 1L, AttendanceStatus.PRESENT),
                record(2L, 1L, AttendanceStatus.LATE),
                record(3L, 1L, AttendanceStatus.ABSENT),
                record(4L, 1L, AttendanceStatus.EXCUSED)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1L));
            StudentStatsResponse stats = attendanceService.getStudentStats(1L, null, null);

            assertEquals(1L, stats.studentId());
            assertEquals(4, stats.totalSessions());
            assertEquals(1, stats.present());
            assertEquals(1, stats.late());
            assertEquals(1, stats.absent());
            assertEquals(1, stats.excused());
            assertEquals(50.0, stats.presenceRate());
            assertEquals(25.0, stats.absenceRate());
            assertEquals(25.0, stats.justifiedAbsenceRate());
            assertEquals(25.0, stats.thresholdPercent());
            assertFalse(stats.atRisk());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2L));
            assertThrows(ForbiddenException.class, () -> attendanceService.getStudentStats(1L, null, null));

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(4, attendanceService.getStudentStats(1L, null, null).totalSessions());
        }
    }

    @Test
    void getStudentStatsFlagsAtRiskAndHandlesEmptyHistory() {
        when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(2L)).thenReturn(List.of(
                record(1L, 2L, AttendanceStatus.ABSENT),
                record(2L, 2L, AttendanceStatus.ABSENT),
                record(3L, 2L, AttendanceStatus.PRESENT)));
        when(attendanceRepository.findByStudentIdOrderBySessionDateDescIdDesc(6L)).thenReturn(List.of());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());

            StudentStatsResponse atRisk = attendanceService.getStudentStats(2L, null, null);
            assertEquals(3, atRisk.totalSessions());
            assertEquals(33.33, atRisk.presenceRate());
            assertEquals(66.67, atRisk.absenceRate());
            assertEquals(0.0, atRisk.justifiedAbsenceRate());
            assertTrue(atRisk.atRisk());

            StudentStatsResponse empty = attendanceService.getStudentStats(6L, null, null);
            assertEquals(0, empty.totalSessions());
            assertEquals(0.0, empty.presenceRate());
            assertEquals(0.0, empty.absenceRate());
            assertEquals(0.0, empty.justifiedAbsenceRate());
            assertFalse(empty.atRisk());
        }
    }

    @Test
    void getStudentStatsAppliesDateRangeFilters() {
        LocalDate from = LocalDate.of(2026, 12, 15);
        LocalDate to = LocalDate.of(2026, 12, 18);
        when(attendanceRepository.findByStudentIdAndSessionDateBetweenOrderBySessionDateDescIdDesc(1L, from, to))
                .thenReturn(List.of(record(9L, 1L, AttendanceStatus.EXCUSED)));
        when(attendanceRepository.findByStudentIdAndSessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(1L, from))
                .thenReturn(List.of(record(9L, 1L, AttendanceStatus.EXCUSED)));
        when(attendanceRepository.findByStudentIdAndSessionDateLessThanEqualOrderBySessionDateDescIdDesc(1L, to))
                .thenReturn(List.of(record(1L, 1L, AttendanceStatus.PRESENT)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());

            StudentStatsResponse between = attendanceService.getStudentStats(1L, from, to);
            assertEquals(1, between.totalSessions());
            assertEquals(100.0, between.justifiedAbsenceRate());
            assertFalse(between.atRisk());

            assertEquals(1, attendanceService.getStudentStats(1L, from, null).totalSessions());
            assertEquals(1, attendanceService.getStudentStats(1L, null, to).totalSessions());

            BadRequestException ex = assertThrows(BadRequestException.class,
                    () -> attendanceService.getStudentStats(1L, to, from));
            assertEquals("'from' date must be before or equal to 'to' date", ex.getMessage());
        }
    }

    @Test
    void getAtRiskStudentsFiltersSortsAndExcludesExcusedAbsences() {
        when(attendanceRepository.findAllByOrderBySessionDateDescIdDesc()).thenReturn(List.of(
                record(1L, 1L, AttendanceStatus.PRESENT),
                record(2L, 1L, AttendanceStatus.LATE),
                record(3L, 1L, AttendanceStatus.ABSENT),
                record(4L, 1L, AttendanceStatus.EXCUSED),
                record(5L, 2L, AttendanceStatus.ABSENT),
                record(6L, 2L, AttendanceStatus.ABSENT),
                record(7L, 5L, AttendanceStatus.ABSENT),
                record(8L, 5L, AttendanceStatus.PRESENT),
                record(9L, 5L, AttendanceStatus.PRESENT)));

        List<StudentStatsResponse> atRisk = attendanceService.getAtRiskStudents(null, null);

        assertEquals(2, atRisk.size());
        assertEquals(2L, atRisk.get(0).studentId());
        assertEquals(100.0, atRisk.get(0).absenceRate());
        assertEquals(5L, atRisk.get(1).studentId());
        assertEquals(33.33, atRisk.get(1).absenceRate());
        assertTrue(atRisk.stream().allMatch(StudentStatsResponse::atRisk));
    }

    @Test
    void getSummaryAggregatesSeedLikeRecords() {
        when(attendanceRepository.findBySessionDateBetweenOrderBySessionDateDescIdDesc(
                LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18))).thenReturn(List.of(
                record(1L, 1L, AttendanceStatus.PRESENT),
                record(2L, 2L, AttendanceStatus.PRESENT),
                record(3L, 3L, AttendanceStatus.PRESENT),
                record(4L, 4L, AttendanceStatus.PRESENT),
                record(5L, 5L, AttendanceStatus.PRESENT),
                record(6L, 1L, AttendanceStatus.LATE),
                record(7L, 2L, AttendanceStatus.ABSENT),
                record(8L, 3L, AttendanceStatus.ABSENT),
                record(9L, 4L, AttendanceStatus.ABSENT),
                record(10L, 5L, AttendanceStatus.ABSENT),
                record(11L, 6L, AttendanceStatus.EXCUSED)));

        StatsSummaryResponse summary = attendanceService.getSummary(
                LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 18));

        assertEquals(11, summary.total());
        assertEquals(5, summary.present());
        assertEquals(1, summary.late());
        assertEquals(4, summary.absent());
        assertEquals(1, summary.excused());
        assertEquals(54.55, summary.presenceRate());
        assertEquals(36.36, summary.absenceRate());
        assertEquals(9.09, summary.justifiedAbsenceRate());
        assertEquals(25.0, summary.thresholdPercent());

        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> attendanceService.getSummary(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 14)));
        assertEquals("'from' date must be before or equal to 'to' date", ex.getMessage());
    }

    @Test
    void groupAndSubjectStatsAggregatePerKeyAndSupportOpenRanges() {
        LocalDate from = LocalDate.of(2026, 12, 14);
        List<Attendance> records = List.of(
                record(1L, 1L, 1L, 1L, 1L, DATE, AttendanceStatus.PRESENT),
                record(2L, 1L, 2L, 1L, 1L, DATE, AttendanceStatus.PRESENT),
                record(3L, 1L, 3L, 1L, 1L, DATE, AttendanceStatus.ABSENT),
                record(4L, 2L, 1L, 2L, 2L, DATE, AttendanceStatus.LATE),
                record(5L, 2L, 1L, 2L, 2L, DATE, AttendanceStatus.ABSENT),
                record(6L, 2L, 4L, 3L, 2L, DATE, AttendanceStatus.EXCUSED));
        when(attendanceRepository.findBySessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(from)).thenReturn(records);
        when(attendanceRepository.findBySessionDateLessThanEqualOrderBySessionDateDescIdDesc(from)).thenReturn(records);

        List<GroupStatsResponse> groupStats = attendanceService.getGroupStats(from, null);
        assertEquals(2, groupStats.size());
        assertEquals(1L, groupStats.get(0).groupId());
        assertEquals(3, groupStats.get(0).total());
        assertEquals(2, groupStats.get(0).present());
        assertEquals(1, groupStats.get(0).absent());
        assertEquals(66.67, groupStats.get(0).presenceRate());
        assertEquals(33.33, groupStats.get(0).absenceRate());
        assertEquals(2L, groupStats.get(1).groupId());
        assertEquals(3, groupStats.get(1).total());
        assertEquals(1, groupStats.get(1).late());
        assertEquals(1, groupStats.get(1).absent());
        assertEquals(1, groupStats.get(1).excused());
        assertEquals(33.33, groupStats.get(1).presenceRate());
        assertEquals(33.33, groupStats.get(1).absenceRate());
        assertEquals(33.33, groupStats.get(1).justifiedAbsenceRate());

        List<SubjectStatsResponse> subjectStats = attendanceService.getSubjectStats(null, from);
        assertEquals(3, subjectStats.size());
        assertEquals(1L, subjectStats.get(0).subjectId());
        assertEquals(3, subjectStats.get(0).total());
        assertEquals(66.67, subjectStats.get(0).presenceRate());
        assertEquals(2L, subjectStats.get(1).subjectId());
        assertEquals(2, subjectStats.get(1).total());
        assertEquals(50.0, subjectStats.get(1).absenceRate());
        assertEquals(3L, subjectStats.get(2).subjectId());
        assertEquals(1, subjectStats.get(2).total());
        assertEquals(100.0, subjectStats.get(2).justifiedAbsenceRate());
    }

    @Test
    void getAllStudentStatsOrdersAtRiskFirstThenAbsenceRateThenStudentId() {
        when(attendanceRepository.findAllByOrderBySessionDateDescIdDesc()).thenReturn(List.of(
                record(1L, 1L, AttendanceStatus.PRESENT),
                record(2L, 1L, AttendanceStatus.PRESENT),
                record(3L, 2L, AttendanceStatus.ABSENT),
                record(4L, 3L, AttendanceStatus.ABSENT),
                record(5L, 3L, AttendanceStatus.PRESENT),
                record(6L, 4L, AttendanceStatus.PRESENT),
                record(7L, 4L, AttendanceStatus.LATE)));

        List<StudentStatsResponse> all = attendanceService.getAllStudentStats(null, null);

        assertEquals(List.of(2L, 3L, 1L, 4L), all.stream().map(StudentStatsResponse::studentId).toList());
        assertTrue(all.get(0).atRisk());
        assertTrue(all.get(1).atRisk());
        assertFalse(all.get(2).atRisk());
        assertFalse(all.get(3).atRisk());
        assertEquals(50.0, all.get(1).absenceRate());
        assertEquals(0.0, all.get(3).absenceRate());
        assertEquals(100.0, all.get(3).presenceRate());
    }

    @Test
    void emptyRepositoryProducesZeroedSummaryAndEmptyBreakdowns() {
        when(attendanceRepository.findAllByOrderBySessionDateDescIdDesc()).thenReturn(List.of());

        StatsSummaryResponse summary = attendanceService.getSummary(null, null);
        assertEquals(0, summary.total());
        assertEquals(0.0, summary.presenceRate());
        assertEquals(0.0, summary.absenceRate());
        assertEquals(0.0, summary.justifiedAbsenceRate());
        assertTrue(attendanceService.getAtRiskStudents(null, null).isEmpty());
        assertTrue(attendanceService.getAllStudentStats(null, null).isEmpty());
        assertTrue(attendanceService.getGroupStats(null, null).isEmpty());
        assertTrue(attendanceService.getSubjectStats(null, null).isEmpty());
    }
}
