package com.campusflow.justification.service;

import com.campusflow.common.events.EventTopology;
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
import com.campusflow.justification.repository.JustificationHistoryRepository;
import com.campusflow.justification.repository.JustificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JustificationServiceTest {

    @Mock
    private JustificationRepository justificationRepository;
    @Mock
    private JustificationHistoryRepository historyRepository;
    @Mock
    private AttendanceClient attendanceClient;
    @Mock
    private EventPublisher eventPublisher;
    @InjectMocks
    private JustificationService justificationService;

    private AuthenticatedUser admin() {
        return new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null);
    }

    private AuthenticatedUser student(long studentId) {
        return new AuthenticatedUser(3L + studentId, "student" + studentId + "@campusflow.com", "STUDENT", studentId, null);
    }

    private AuthenticatedUser professor() {
        return new AuthenticatedUser(2L, "prof@campusflow.com", "PROFESSOR", null, 1L);
    }

    private MockMultipartFile pdfFile(String originalFilename) {
        return new MockMultipartFile("file", originalFilename, "application/pdf", "contenu-pdf".getBytes(StandardCharsets.UTF_8));
    }

    private RemoteAttendanceResponse attendance(long id, long studentId, String status) {
        return new RemoteAttendanceResponse(id, studentId, 1L, 1L, 1L, LocalDate.of(2026, 12, 18), status, null, 1L, null);
    }

    private Justification justification(Long id, Long attendanceId, Long studentId, JustificationStatus status) {
        return Justification.builder()
                .id(id)
                .attendanceId(attendanceId)
                .studentId(studentId)
                .reason("Raison")
                .fileName("fichier.pdf")
                .contentType("application/pdf")
                .fileSize(7L)
                .fileData("contenu".getBytes(StandardCharsets.UTF_8))
                .status(status)
                .build();
    }

    @Test
    void submitRejectsNonStudentAndUnlinkedStudent() {
        MockMultipartFile file = pdfFile("justificatif.pdf");
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            ForbiddenException adminEx = assertThrows(ForbiddenException.class,
                    () -> justificationService.submit(10L, "raison", file));
            assertEquals("Only a student can submit a justification", adminEx.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor());
            assertThrows(ForbiddenException.class, () -> justificationService.submit(10L, "raison", file));

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            ForbiddenException unlinkedEx = assertThrows(ForbiddenException.class,
                    () -> justificationService.submit(10L, "raison", file));
            assertEquals("This student account is not linked to a student profile", unlinkedEx.getMessage());
        }
        verifyNoInteractions(attendanceClient, justificationRepository, historyRepository, eventPublisher);
    }

    @Test
    void submitValidatesFilePresenceSizeAndType() {
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));

            BadRequestException missing = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", null));
            assertEquals("A justification file is required (PDF, PNG or JPEG)", missing.getMessage());

            MockMultipartFile empty = new MockMultipartFile("file", "vide.pdf", "application/pdf", new byte[0]);
            BadRequestException emptyEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", empty));
            assertEquals("A justification file is required (PDF, PNG or JPEG)", emptyEx.getMessage());

            MockMultipartFile oversized = new MockMultipartFile("file", "grand.pdf", "application/pdf",
                    new byte[5 * 1024 * 1024 + 1]);
            BadRequestException sizeEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", oversized));
            assertEquals("The justification file must not exceed 5 MB", sizeEx.getMessage());

            MockMultipartFile text = new MockMultipartFile("file", "note.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));
            BadRequestException typeEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", text));
            assertEquals("Unsupported file type 'text/plain'. Allowed types: application/pdf, image/png, image/jpeg", typeEx.getMessage());

            MockMultipartFile noType = new MockMultipartFile("file", "notype.pdf", null, "hello".getBytes(StandardCharsets.UTF_8));
            BadRequestException nullTypeEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", noType));
            assertEquals("Unsupported file type 'null'. Allowed types: application/pdf, image/png, image/jpeg", nullTypeEx.getMessage());
        }
        verifyNoInteractions(attendanceClient, justificationRepository, historyRepository, eventPublisher);
    }

    @Test
    void submitRejectsAttendanceOfAnotherStudent() {
        when(attendanceClient.getAttendance(10L)).thenReturn(attendance(10L, 2L, "ABSENT"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));
            ForbiddenException ex = assertThrows(ForbiddenException.class,
                    () -> justificationService.submit(10L, "raison", pdfFile("justificatif.pdf")));
            assertEquals("A student can only submit a justification for their own absences", ex.getMessage());
        }
        verify(justificationRepository, never()).save(any());
        verifyNoInteractions(historyRepository, eventPublisher);
    }

    @Test
    void submitRejectsAttendanceThatIsNotAbsentOrLate() {
        when(attendanceClient.getAttendance(1L)).thenReturn(attendance(1L, 1L, "PRESENT"));
        when(attendanceClient.getAttendance(9L)).thenReturn(attendance(9L, 1L, "EXCUSED"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));

            BadRequestException presentEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(1L, "raison", pdfFile("justificatif.pdf")));
            assertEquals("Only ABSENT or LATE attendance records can be justified (current status: PRESENT)", presentEx.getMessage());

            BadRequestException excusedEx = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(9L, "raison", pdfFile("justificatif.pdf")));
            assertEquals("Only ABSENT or LATE attendance records can be justified (current status: EXCUSED)", excusedEx.getMessage());
        }
        verifyNoInteractions(justificationRepository, historyRepository, eventPublisher);
    }

    @Test
    void submitRejectsWhenPendingJustificationAlreadyExists() {
        when(attendanceClient.getAttendance(8L)).thenReturn(attendance(8L, 5L, "ABSENT"));
        when(justificationRepository.existsByAttendanceIdAndStatus(8L, JustificationStatus.PENDING)).thenReturn(true);

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(5));
            ConflictException ex = assertThrows(ConflictException.class,
                    () -> justificationService.submit(8L, "raison", pdfFile("justificatif.pdf")));
            assertEquals("A justification is already pending for attendance 8", ex.getMessage());
        }
        verify(justificationRepository, never()).save(any());
        verifyNoInteractions(historyRepository, eventPublisher);
    }

    @Test
    void submitPersistsPendingJustificationAndSubmittedHistory() {
        MockMultipartFile file = pdfFile("certificat.pdf");
        when(attendanceClient.getAttendance(10L)).thenReturn(attendance(10L, 1L, "ABSENT"));
        when(justificationRepository.existsByAttendanceIdAndStatus(10L, JustificationStatus.PENDING)).thenReturn(false);
        when(justificationRepository.save(any(Justification.class))).thenAnswer(invocation -> {
            Justification saved = invocation.getArgument(0);
            saved.setId(3L);
            return saved;
        });

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));
            JustificationResponse response = justificationService.submit(10L, "  Rendez-vous medical  ", file);

            assertEquals(3L, response.id());
            assertEquals(10L, response.attendanceId());
            assertEquals(1L, response.studentId());
            assertEquals("Rendez-vous medical", response.reason());
            assertEquals("certificat.pdf", response.fileName());
            assertEquals("application/pdf", response.contentType());
            assertEquals(file.getSize(), response.fileSize());
            assertEquals(JustificationStatus.PENDING, response.status());
            assertNull(response.reviewedBy());
            assertNull(response.reviewedAt());
            assertNull(response.rejectionReason());
        }

        ArgumentCaptor<Justification> justificationCaptor = ArgumentCaptor.forClass(Justification.class);
        verify(justificationRepository).save(justificationCaptor.capture());
        Justification saved = justificationCaptor.getValue();
        assertArrayEquals("contenu-pdf".getBytes(StandardCharsets.UTF_8), saved.getFileData());
        assertEquals(JustificationStatus.PENDING, saved.getStatus());

        ArgumentCaptor<JustificationHistory> historyCaptor = ArgumentCaptor.forClass(JustificationHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        JustificationHistory history = historyCaptor.getValue();
        assertEquals(3L, history.getJustificationId());
        assertEquals(HistoryAction.SUBMITTED, history.getAction());
        assertEquals(4L, history.getPerformedBy());
        assertEquals("Justificatif soumis : Rendez-vous medical", history.getComment());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void submitAcceptsLateWithImageAndSanitizesFileNameAndBlankReason() {
        MockMultipartFile windowsPath = new MockMultipartFile("file", "C:\\Users\\alice\\Documents\\certificat.PNG",
                "image/png", new byte[]{1, 2, 3});
        MockMultipartFile blankName = new MockMultipartFile("file", "   ", "image/jpeg", new byte[]{4, 5});
        when(attendanceClient.getAttendance(2L)).thenReturn(attendance(2L, 1L, "LATE"));
        when(attendanceClient.getAttendance(6L)).thenReturn(attendance(6L, 1L, "late"));
        when(justificationRepository.existsByAttendanceIdAndStatus(2L, JustificationStatus.PENDING)).thenReturn(false);
        when(justificationRepository.existsByAttendanceIdAndStatus(6L, JustificationStatus.PENDING)).thenReturn(false);
        when(justificationRepository.save(any(Justification.class))).thenAnswer(invocation -> {
            Justification saved = invocation.getArgument(0);
            saved.setId(saved.getAttendanceId() == 2L ? 3L : 4L);
            return saved;
        });

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));

            JustificationResponse first = justificationService.submit(2L, "   ", windowsPath);
            assertEquals(3L, first.id());
            assertEquals("certificat.PNG", first.fileName());
            assertEquals("image/png", first.contentType());
            assertEquals(3L, first.fileSize());
            assertNull(first.reason());

            JustificationResponse second = justificationService.submit(6L, null, blankName);
            assertEquals(4L, second.id());
            assertEquals("justification", second.fileName());
            assertEquals("image/jpeg", second.contentType());
            assertEquals(2L, second.fileSize());
            assertNull(second.reason());
        }

        ArgumentCaptor<JustificationHistory> historyCaptor = ArgumentCaptor.forClass(JustificationHistory.class);
        verify(historyRepository, times(2)).save(historyCaptor.capture());
        assertEquals("Justificatif soumis", historyCaptor.getAllValues().get(0).getComment());
        assertEquals("Justificatif soumis", historyCaptor.getAllValues().get(1).getComment());
    }

    @Test
    void submitWrapsUnreadableFileAsBadRequest() {
        when(attendanceClient.getAttendance(10L)).thenReturn(attendance(10L, 1L, "ABSENT"));
        when(justificationRepository.existsByAttendanceIdAndStatus(10L, JustificationStatus.PENDING)).thenReturn(false);
        MultipartFile unreadable = new MockMultipartFile("file", "certificat.pdf", "application/pdf", "data".getBytes(StandardCharsets.UTF_8)) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("disk failure");
            }
        };

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));
            BadRequestException ex = assertThrows(BadRequestException.class,
                    () -> justificationService.submit(10L, "raison", unreadable));
            assertEquals("Unable to read the uploaded file: disk failure", ex.getMessage());
        }
        verify(justificationRepository, never()).save(any());
        verifyNoInteractions(historyRepository, eventPublisher);
    }

    @Test
    void findAllAppliesStatusAndStudentFilters() {
        Justification pending = justification(2L, 8L, 5L, JustificationStatus.PENDING);
        Justification approved = justification(1L, 9L, 1L, JustificationStatus.APPROVED);
        when(justificationRepository.findAllByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(pending, approved));
        when(justificationRepository.findByStatusOrderByCreatedAtDescIdDesc(JustificationStatus.PENDING)).thenReturn(List.of(pending));
        when(justificationRepository.findByStudentIdOrderByCreatedAtDescIdDesc(1L)).thenReturn(List.of(approved));
        when(justificationRepository.findByStudentIdAndStatusOrderByCreatedAtDescIdDesc(5L, JustificationStatus.PENDING))
                .thenReturn(List.of(pending));

        assertEquals(2, justificationService.findAll(null, null).size());
        List<JustificationResponse> byStatus = justificationService.findAll(JustificationStatus.PENDING, null);
        assertEquals(1, byStatus.size());
        assertEquals(2L, byStatus.get(0).id());
        assertEquals(1, justificationService.findAll(null, 1L).size());
        assertEquals(1, justificationService.findAll(JustificationStatus.PENDING, 5L).size());
        verify(justificationRepository).findAllByOrderByCreatedAtDescIdDesc();
        verify(justificationRepository).findByStatusOrderByCreatedAtDescIdDesc(JustificationStatus.PENDING);
        verify(justificationRepository).findByStudentIdOrderByCreatedAtDescIdDesc(1L);
        verify(justificationRepository).findByStudentIdAndStatusOrderByCreatedAtDescIdDesc(5L, JustificationStatus.PENDING);
    }

    @Test
    void findByStudentEnforcesStudentOwnership() {
        when(justificationRepository.findByStudentIdOrderByCreatedAtDescIdDesc(1L)).thenReturn(List.of(
                justification(1L, 9L, 1L, JustificationStatus.APPROVED)));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));
            assertEquals(1, justificationService.findByStudent(1L).size());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2));
            ForbiddenException ex = assertThrows(ForbiddenException.class, () -> justificationService.findByStudent(1L));
            assertEquals("A student can only consult their own justifications", ex.getMessage());

            security.when(SecurityUtils::getCurrentUser).thenReturn(new AuthenticatedUser(4L, "s@campusflow.com", "STUDENT", null, null));
            assertThrows(ForbiddenException.class, () -> justificationService.findByStudent(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(1, justificationService.findByStudent(1L).size());
        }
        verify(justificationRepository, times(2)).findByStudentIdOrderByCreatedAtDescIdDesc(1L);
    }

    @Test
    void readEndpointsEnforceOwnershipAndRoleRules() {
        Justification approved = justification(1L, 9L, 1L, JustificationStatus.APPROVED);
        when(justificationRepository.findById(1L)).thenReturn(Optional.of(approved));
        when(justificationRepository.findById(999L)).thenReturn(Optional.empty());
        when(historyRepository.findByJustificationIdOrderByCreatedAtAscIdAsc(1L)).thenReturn(List.of(
                JustificationHistory.builder().id(10L).justificationId(1L).action(HistoryAction.SUBMITTED)
                        .performedBy(4L).comment("Justificatif soumis").build(),
                JustificationHistory.builder().id(11L).justificationId(1L).action(HistoryAction.APPROVED)
                        .performedBy(1L).comment("Justification approuvée").build()));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(student(1));
            assertEquals(1L, justificationService.findById(1L).id());

            JustificationFile file = justificationService.downloadFile(1L);
            assertEquals("fichier.pdf", file.fileName());
            assertEquals("application/pdf", file.contentType());
            assertArrayEquals("contenu".getBytes(StandardCharsets.UTF_8), file.data());

            List<JustificationHistoryResponse> history = justificationService.findHistory(1L);
            assertEquals(2, history.size());
            assertEquals(HistoryAction.SUBMITTED, history.get(0).action());
            assertEquals(4L, history.get(0).performedBy());
            assertEquals(HistoryAction.APPROVED, history.get(1).action());
            assertEquals("Justification approuvée", history.get(1).comment());

            security.when(SecurityUtils::getCurrentUser).thenReturn(student(2));
            ForbiddenException otherStudent = assertThrows(ForbiddenException.class, () -> justificationService.findById(1L));
            assertEquals("A student can only consult their own justifications", otherStudent.getMessage());
            assertThrows(ForbiddenException.class, () -> justificationService.downloadFile(1L));
            assertThrows(ForbiddenException.class, () -> justificationService.findHistory(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(professor());
            ForbiddenException profEx = assertThrows(ForbiddenException.class, () -> justificationService.findById(1L));
            assertEquals("Professors are not allowed to consult justifications", profEx.getMessage());
            assertThrows(ForbiddenException.class, () -> justificationService.downloadFile(1L));

            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            assertEquals(1L, justificationService.findById(1L).id());
            assertEquals("fichier.pdf", justificationService.downloadFile(1L).fileName());
            assertEquals(2, justificationService.findHistory(1L).size());

            ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                    () -> justificationService.findById(999L));
            assertEquals("Justification not found with id 999", notFound.getMessage());
            assertThrows(ResourceNotFoundException.class, () -> justificationService.downloadFile(999L));
            assertThrows(ResourceNotFoundException.class, () -> justificationService.findHistory(999L));
        }
        verify(historyRepository, times(2)).findByJustificationIdOrderByCreatedAtAscIdAsc(1L);
    }

    @Test
    void approveExcusesAttendancePersistsDecisionPublishesEventAndWritesHistory() {
        Justification pending = justification(2L, 8L, 5L, JustificationStatus.PENDING);
        when(justificationRepository.findById(2L)).thenReturn(Optional.of(pending));
        when(justificationRepository.save(pending)).thenReturn(pending);
        when(attendanceClient.excuse(8L, new ExcuseRequest(2L))).thenReturn(attendance(8L, 5L, "EXCUSED"));

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            JustificationResponse response = justificationService.approve(2L);

            assertEquals(JustificationStatus.APPROVED, response.status());
            assertEquals(1L, response.reviewedBy());
            assertNotNull(response.reviewedAt());
            assertNull(response.rejectionReason());
        }

        InOrder order = inOrder(attendanceClient, justificationRepository, historyRepository, eventPublisher);
        order.verify(attendanceClient).excuse(8L, new ExcuseRequest(2L));
        order.verify(justificationRepository).save(pending);
        order.verify(historyRepository).save(any(JustificationHistory.class));
        order.verify(eventPublisher).publishAfterCommit(any(JustificationDecidedEvent.class));

        ArgumentCaptor<JustificationHistory> historyCaptor = ArgumentCaptor.forClass(JustificationHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        assertEquals(2L, historyCaptor.getValue().getJustificationId());
        assertEquals(HistoryAction.APPROVED, historyCaptor.getValue().getAction());
        assertEquals(1L, historyCaptor.getValue().getPerformedBy());
        assertEquals("Justification approuvée, absence marquée comme justifiée (EXCUSED)", historyCaptor.getValue().getComment());

        ArgumentCaptor<JustificationDecidedEvent> eventCaptor = ArgumentCaptor.forClass(JustificationDecidedEvent.class);
        verify(eventPublisher).publishAfterCommit(eventCaptor.capture());
        JustificationDecidedEvent event = eventCaptor.getValue();
        assertNotNull(event.eventId());
        assertEquals(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY, event.routingKey());
        assertEquals("justification.decided", event.routingKey());
        assertEquals(2L, event.justificationId());
        assertEquals(8L, event.attendanceId());
        assertEquals(5L, event.studentId());
        assertEquals(JustificationDecision.APPROVED, event.decision());
        assertNull(event.rejectionReason());
        assertNotNull(event.occurredAt());
    }

    @Test
    void approveRejectsNonPendingAndUnknownJustifications() {
        Justification approved = justification(1L, 9L, 1L, JustificationStatus.APPROVED);
        Justification rejected = justification(3L, 7L, 4L, JustificationStatus.REJECTED);
        when(justificationRepository.findById(1L)).thenReturn(Optional.of(approved));
        when(justificationRepository.findById(3L)).thenReturn(Optional.of(rejected));
        when(justificationRepository.findById(999L)).thenReturn(Optional.empty());

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());

            ConflictException approvedEx = assertThrows(ConflictException.class, () -> justificationService.approve(1L));
            assertEquals("Justification 1 has already been processed (status: APPROVED)", approvedEx.getMessage());

            ConflictException rejectedEx = assertThrows(ConflictException.class, () -> justificationService.approve(3L));
            assertEquals("Justification 3 has already been processed (status: REJECTED)", rejectedEx.getMessage());

            ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                    () -> justificationService.approve(999L));
            assertEquals("Justification not found with id 999", notFound.getMessage());
        }
        verify(attendanceClient, never()).excuse(anyLong(), any());
        verify(justificationRepository, never()).save(any());
        verifyNoInteractions(historyRepository, eventPublisher);
    }

    @Test
    void rejectTrimsReasonPersistsDecisionPublishesEventAndWritesHistory() {
        Justification pending = justification(2L, 8L, 5L, JustificationStatus.PENDING);
        when(justificationRepository.findById(2L)).thenReturn(Optional.of(pending));
        when(justificationRepository.save(pending)).thenReturn(pending);

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());
            JustificationResponse response = justificationService.reject(2L,
                    new JustificationDecisionRequest("  Document illisible  "));

            assertEquals(JustificationStatus.REJECTED, response.status());
            assertEquals(1L, response.reviewedBy());
            assertNotNull(response.reviewedAt());
            assertEquals("Document illisible", response.rejectionReason());
        }

        verify(justificationRepository).save(pending);
        ArgumentCaptor<JustificationHistory> historyCaptor = ArgumentCaptor.forClass(JustificationHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        assertEquals(2L, historyCaptor.getValue().getJustificationId());
        assertEquals(HistoryAction.REJECTED, historyCaptor.getValue().getAction());
        assertEquals(1L, historyCaptor.getValue().getPerformedBy());
        assertEquals("Justification rejetée : Document illisible", historyCaptor.getValue().getComment());

        ArgumentCaptor<JustificationDecidedEvent> eventCaptor = ArgumentCaptor.forClass(JustificationDecidedEvent.class);
        verify(eventPublisher).publishAfterCommit(eventCaptor.capture());
        JustificationDecidedEvent event = eventCaptor.getValue();
        assertNotNull(event.eventId());
        assertEquals(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY, event.routingKey());
        assertEquals(2L, event.justificationId());
        assertEquals(8L, event.attendanceId());
        assertEquals(5L, event.studentId());
        assertEquals(JustificationDecision.REJECTED, event.decision());
        assertEquals("Document illisible", event.rejectionReason());
        assertNotNull(event.occurredAt());
        verifyNoInteractions(attendanceClient);
    }

    @Test
    void rejectRejectsNonPendingAndUnknownJustifications() {
        Justification approved = justification(1L, 9L, 1L, JustificationStatus.APPROVED);
        Justification pending = justification(2L, 8L, 5L, JustificationStatus.PENDING);
        when(justificationRepository.findById(1L)).thenReturn(Optional.of(approved));
        when(justificationRepository.findById(2L)).thenReturn(Optional.of(pending));
        when(justificationRepository.findById(999L)).thenReturn(Optional.empty());
        when(justificationRepository.save(pending)).thenReturn(pending);

        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(admin());

            ConflictException ex = assertThrows(ConflictException.class,
                    () -> justificationService.reject(1L, new JustificationDecisionRequest("Trop tard")));
            assertEquals("Justification 1 has already been processed (status: APPROVED)", ex.getMessage());

            ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                    () -> justificationService.reject(999L, new JustificationDecisionRequest("Trop tard")));
            assertEquals("Justification not found with id 999", notFound.getMessage());

            JustificationResponse response = justificationService.reject(2L, new JustificationDecisionRequest("Piece jointe manquante"));
            assertEquals(JustificationStatus.REJECTED, response.status());
            assertEquals("Piece jointe manquante", response.rejectionReason());
        }

        verify(justificationRepository, times(1)).save(pending);
        verify(historyRepository, times(1)).save(any(JustificationHistory.class));
        verify(eventPublisher, times(1)).publishAfterCommit(any(JustificationDecidedEvent.class));
        verifyNoInteractions(attendanceClient);
    }
}
