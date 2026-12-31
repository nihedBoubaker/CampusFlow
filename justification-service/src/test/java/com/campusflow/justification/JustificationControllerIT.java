package com.campusflow.justification;

import com.campusflow.common.events.EventTopology;
import com.campusflow.common.events.JustificationDecidedEvent;
import com.campusflow.common.events.JustificationDecision;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.common.messaging.EventPublisher;
import com.campusflow.justification.client.AttendanceClient;
import com.campusflow.justification.client.ExcuseRequest;
import com.campusflow.justification.client.RemoteAttendanceResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class JustificationControllerIT {

    private static final String SEED_PNG_BASE64 =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private AttendanceClient attendanceClient;
    @MockitoBean
    private EventPublisher eventPublisher;

    private static long createdJustificationId;

    private String token(long userId, String role, Long studentId, Long professorId) {
        return jwtService.generateToken(new AuthenticatedUser(userId, "user" + userId + "@campusflow.com", role, studentId, professorId));
    }

    private String adminToken() {
        return token(1L, "ADMIN", null, null);
    }

    private String professorToken() {
        return token(2L, "PROFESSOR", null, 1L);
    }

    private String student1Token() {
        return token(4L, "STUDENT", 1L, null);
    }

    private String student2Token() {
        return token(5L, "STUDENT", 2L, null);
    }

    private String student5Token() {
        return token(8L, "STUDENT", 5L, null);
    }

    private RemoteAttendanceResponse attendance(long id, long studentId, String status) {
        return new RemoteAttendanceResponse(id, studentId, 1L, 1L, 1L, LocalDate.of(2026, 12, 18), status, null, 1L, null);
    }

    @BeforeEach
    void stubAttendanceService() {
        when(attendanceClient.getAttendance(1L)).thenReturn(attendance(1L, 1L, "PRESENT"));
        when(attendanceClient.getAttendance(2L)).thenReturn(attendance(2L, 2L, "ABSENT"));
        when(attendanceClient.getAttendance(8L)).thenReturn(attendance(8L, 5L, "ABSENT"));
        when(attendanceClient.getAttendance(10L)).thenReturn(attendance(10L, 2L, "ABSENT"));
        when(attendanceClient.getAttendance(12L)).thenReturn(attendance(12L, 2L, "PRESENT"));
        when(attendanceClient.getAttendance(999L)).thenThrow(new RemoteResourceNotFoundException("Attendance not found with id 999"));
    }

    private MockMultipartFile file(String name, String contentType, String content) {
        return new MockMultipartFile("file", name, contentType, content.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/justifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/justifications/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/justifications").file(file("a.pdf", "application/pdf", "x")).param("attendanceId", "10"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void roleBasedAccessIsEnforcedOnEndpoints() throws Exception {
        mockMvc.perform(multipart("/api/justifications").file(file("a.pdf", "application/pdf", "x"))
                        .param("attendanceId", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(multipart("/api/justifications").file(file("a.pdf", "application/pdf", "x"))
                        .param("attendanceId", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/justifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/justifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/justifications/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/justifications/1/file").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/justifications/1/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/justifications/2/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/justifications/2/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/justifications/2/reject").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rejectionReason\":\"Non\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/justifications/2/reject").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rejectionReason\":\"Non\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(attendanceClient, eventPublisher);
    }

    @Test
    @Order(3)
    void adminListsAndFiltersSeededJustifications() throws Exception {
        mockMvc.perform(get("/api/justifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].attendanceId").value(8))
                .andExpect(jsonPath("$[0].studentId").value(5))
                .andExpect(jsonPath("$[0].reason").value("Convocation administrative transmise par courrier"))
                .andExpect(jsonPath("$[0].fileName").value("convocation.png"))
                .andExpect(jsonPath("$[0].contentType").value("image/png"))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].reviewedBy").doesNotExist())
                .andExpect(jsonPath("$[0].reviewedAt").doesNotExist())
                .andExpect(jsonPath("$[0].rejectionReason").doesNotExist())
                .andExpect(jsonPath("$[1].id").value(1))
                .andExpect(jsonPath("$[1].attendanceId").value(9))
                .andExpect(jsonPath("$[1].studentId").value(1))
                .andExpect(jsonPath("$[1].fileName").value("certificat-medical.pdf"))
                .andExpect(jsonPath("$[1].contentType").value("application/pdf"))
                .andExpect(jsonPath("$[1].status").value("APPROVED"))
                .andExpect(jsonPath("$[1].reviewedBy").value(1))
                .andExpect(jsonPath("$[1].reviewedAt").exists());

        mockMvc.perform(get("/api/justifications").param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));

        mockMvc.perform(get("/api/justifications").param("status", "APPROVED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(1));

        mockMvc.perform(get("/api/justifications").param("studentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(1));

        mockMvc.perform(get("/api/justifications").param("studentId", "5").param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));

        mockMvc.perform(get("/api/justifications").param("studentId", "1").param("status", "REJECTED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/justifications").param("status", "UNKNOWN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Order(4)
    void studentsConsultOwnJustificationsFilesAndHistory() throws Exception {
        mockMvc.perform(get("/api/justifications/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.status").value("APPROVED"));

        mockMvc.perform(get("/api/justifications/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own justifications"));

        mockMvc.perform(get("/api/justifications/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + student5Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(5));

        mockMvc.perform(get("/api/justifications/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Justification not found with id 999"));

        mockMvc.perform(get("/api/justifications/student/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(1));

        mockMvc.perform(get("/api/justifications/student/5").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own justifications"));

        mockMvc.perform(get("/api/justifications/student/5").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(2));

        mockMvc.perform(get("/api/justifications/1/file").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("certificat-medical.pdf")))
                .andExpect(content().string(containsString("Certificat medical")));

        mockMvc.perform(get("/api/justifications/2/file").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("convocation.png")))
                .andExpect(content().bytes(Base64.getDecoder().decode(SEED_PNG_BASE64)));

        mockMvc.perform(get("/api/justifications/2/file").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/justifications/1/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].justificationId").value(1))
                .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].performedBy").value(4))
                .andExpect(jsonPath("$[0].comment").value("Justificatif soumis : Rendez-vous médical avec certificat du médecin"))
                .andExpect(jsonPath("$[1].action").value("APPROVED"))
                .andExpect(jsonPath("$[1].performedBy").value(1))
                .andExpect(jsonPath("$[1].comment").value("Justification approuvée, absence marquée comme justifiée (EXCUSED)"));

        mockMvc.perform(get("/api/justifications/2/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].performedBy").value(8))
                .andExpect(jsonPath("$[0].comment").value("Justificatif soumis : Convocation administrative transmise par courrier"));

        mockMvc.perform(get("/api/justifications/2/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(5)
    void studentsSubmitJustificationsWithFileValidation() throws Exception {
        mockMvc.perform(multipart("/api/justifications").file(file("certificat.pdf", "application/pdf", "PDF-CONTENT"))
                        .param("attendanceId", "8")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only submit a justification for their own absences"));

        mockMvc.perform(multipart("/api/justifications").file(file("certificat.pdf", "application/pdf", "PDF-CONTENT"))
                        .param("attendanceId", "12")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only ABSENT or LATE attendance records can be justified (current status: PRESENT)"));

        mockMvc.perform(multipart("/api/justifications").file(file("certificat.pdf", "application/pdf", "PDF-CONTENT"))
                        .param("attendanceId", "999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Attendance not found with id 999"));

        mockMvc.perform(multipart("/api/justifications").file(file("certificat.pdf", "application/pdf", "PDF-CONTENT"))
                        .param("attendanceId", "8")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student5Token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A justification is already pending for attendance 8"));

        mockMvc.perform(multipart("/api/justifications").file(file("note.txt", "text/plain", "hello"))
                        .param("attendanceId", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Unsupported file type 'text/plain'. Allowed types: application/pdf, image/png, image/jpeg"));

        mockMvc.perform(multipart("/api/justifications")
                        .param("attendanceId", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Required request part 'file' is missing"));

        mockMvc.perform(multipart("/api/justifications")
                        .file(new MockMultipartFile("file", "grand.pdf", "application/pdf", new byte[5 * 1024 * 1024 + 1]))
                        .param("attendanceId", "10")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The justification file must not exceed 5 MB"));

        mockMvc.perform(multipart("/api/justifications").file(file("certificat.pdf", "application/pdf", "PDF-CONTENT"))
                        .param("attendanceId", "10")
                        .param("reason", "  Rendez-vous medical  ")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.attendanceId").value(10))
                .andExpect(jsonPath("$.studentId").value(2))
                .andExpect(jsonPath("$.reason").value("Rendez-vous medical"))
                .andExpect(jsonPath("$.fileName").value("certificat.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.fileSize").value(11))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.reviewedBy").doesNotExist())
                .andExpect(jsonPath("$.rejectionReason").doesNotExist())
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdJustificationId = node.get("id").asLong();
                });

        assertEquals(3L, createdJustificationId);

        mockMvc.perform(get("/api/justifications/" + createdJustificationId + "/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].performedBy").value(5))
                .andExpect(jsonPath("$[0].comment").value("Justificatif soumis : Rendez-vous medical"));

        verifyNoInteractions(eventPublisher);
    }

    @Test
    @Order(6)
    void adminApprovesPendingJustificationWhichExcusesAttendanceAndPublishesEvent() throws Exception {
        clearInvocations(eventPublisher);
        mockMvc.perform(put("/api/justifications/2/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value(1))
                .andExpect(jsonPath("$.reviewedAt").exists())
                .andExpect(jsonPath("$.rejectionReason").doesNotExist());

        verify(attendanceClient).excuse(eq(8L), argThat((ExcuseRequest request) -> request != null && Long.valueOf(2L).equals(request.justificationId())));

        ArgumentCaptor<JustificationDecidedEvent> captor = ArgumentCaptor.forClass(JustificationDecidedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        JustificationDecidedEvent event = captor.getValue();
        assertEquals(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY, event.routingKey());
        assertEquals(2L, event.justificationId());
        assertEquals(8L, event.attendanceId());
        assertEquals(5L, event.studentId());
        assertEquals(JustificationDecision.APPROVED, event.decision());
        assertEquals(null, event.rejectionReason());

        mockMvc.perform(get("/api/justifications/2/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].action").value("APPROVED"))
                .andExpect(jsonPath("$[1].performedBy").value(1))
                .andExpect(jsonPath("$[1].comment").value("Justification approuvée, absence marquée comme justifiée (EXCUSED)"));

        mockMvc.perform(put("/api/justifications/2/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Justification 2 has already been processed (status: APPROVED)"));

        mockMvc.perform(put("/api/justifications/1/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Justification 1 has already been processed (status: APPROVED)"));

        mockMvc.perform(put("/api/justifications/999/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Justification not found with id 999"));

        verify(attendanceClient, times(1)).excuse(any(), any());
    }

    @Test
    @Order(7)
    void adminRejectsPendingJustificationWithMandatoryReason() throws Exception {
        clearInvocations(eventPublisher);
        mockMvc.perform(put("/api/justifications/" + createdJustificationId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rejectionReason\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rejectionReason").exists());

        mockMvc.perform(put("/api/justifications/" + createdJustificationId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rejectionReason").exists());

        mockMvc.perform(put("/api/justifications/" + createdJustificationId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rejectionReason\":\"  Document illisible  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Document illisible"))
                .andExpect(jsonPath("$.reviewedBy").value(1))
                .andExpect(jsonPath("$.reviewedAt").exists());

        verify(attendanceClient, never()).excuse(eq(10L), any());

        ArgumentCaptor<JustificationDecidedEvent> captor = ArgumentCaptor.forClass(JustificationDecidedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        JustificationDecidedEvent event = captor.getValue();
        assertEquals(EventTopology.JUSTIFICATION_DECIDED_ROUTING_KEY, event.routingKey());
        assertEquals(3L, event.justificationId());
        assertEquals(10L, event.attendanceId());
        assertEquals(2L, event.studentId());
        assertEquals(JustificationDecision.REJECTED, event.decision());
        assertEquals("Document illisible", event.rejectionReason());

        mockMvc.perform(get("/api/justifications/" + createdJustificationId + "/history")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].action").value("REJECTED"))
                .andExpect(jsonPath("$[1].performedBy").value(1))
                .andExpect(jsonPath("$[1].comment").value("Justification rejetée : Document illisible"));

        mockMvc.perform(put("/api/justifications/" + createdJustificationId + "/reject")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"rejectionReason\":\"Encore\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Justification 3 has already been processed (status: REJECTED)"));

        mockMvc.perform(put("/api/justifications/" + createdJustificationId + "/approve")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Justification 3 has already been processed (status: REJECTED)"));
    }

    @Test
    @Order(8)
    void approvalOfNewJustificationPersistsDecisionAndPublishesEvent() throws Exception {
        clearInvocations(eventPublisher);
        mockMvc.perform(multipart("/api/justifications").file(file("preuve.png", "image/png", "PNG-CONTENT"))
                        .param("attendanceId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.attendanceId").value(2))
                .andExpect(jsonPath("$.studentId").value(2))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.fileName").value("preuve.png"))
                .andExpect(jsonPath("$.reason").doesNotExist());

        mockMvc.perform(put("/api/justifications/4/approve").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value(1));

        verify(attendanceClient).excuse(eq(2L), argThat((ExcuseRequest request) -> request != null && Long.valueOf(4L).equals(request.justificationId())));
        verify(eventPublisher, times(1)).publishAfterCommit(any(JustificationDecidedEvent.class));

        mockMvc.perform(get("/api/justifications/4").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    @Order(9)
    void finalListingReflectsAllDecisions() throws Exception {
        mockMvc.perform(get("/api/justifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].id").value(4))
                .andExpect(jsonPath("$[0].status").value("APPROVED"))
                .andExpect(jsonPath("$[1].id").value(3))
                .andExpect(jsonPath("$[1].status").value("REJECTED"))
                .andExpect(jsonPath("$[1].rejectionReason").value("Document illisible"))
                .andExpect(jsonPath("$[2].id").value(2))
                .andExpect(jsonPath("$[2].status").value("APPROVED"));

        mockMvc.perform(get("/api/justifications").param("status", "PENDING")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/justifications").param("status", "REJECTED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3));

        mockMvc.perform(get("/api/justifications/student/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + student2Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(4))
                .andExpect(jsonPath("$[1].id").value(3));

        mockMvc.perform(get("/api/justifications/student/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + student1Token()))
                .andExpect(status().isForbidden());
    }
}
