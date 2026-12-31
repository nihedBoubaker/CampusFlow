package com.campusflow.attendance;

import com.campusflow.attendance.client.AcademicClient;
import com.campusflow.attendance.client.RemoteSessionResponse;
import com.campusflow.attendance.client.RemoteStudentResponse;
import com.campusflow.attendance.client.StudentClient;
import com.campusflow.common.events.AttendanceCreatedEvent;
import com.campusflow.common.events.AttendanceStatusChangedEvent;
import com.campusflow.common.events.EventTopology;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.common.messaging.EventPublisher;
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
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AttendanceControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private AcademicClient academicClient;
    @MockitoBean
    private StudentClient studentClient;
    @MockitoBean
    private EventPublisher eventPublisher;

    private static long createdPresentId;
    private static long createdAbsentId;

    private String token(long userId, String role, Long studentId, Long professorId) {
        return jwtService.generateToken(new AuthenticatedUser(userId, "user" + userId + "@campusflow.com", role, studentId, professorId));
    }

    private String adminToken() {
        return token(1L, "ADMIN", null, null);
    }

    private String professor1Token() {
        return token(2L, "PROFESSOR", null, 1L);
    }

    private String professor2Token() {
        return token(3L, "PROFESSOR", null, 2L);
    }

    private String studentToken(long studentId) {
        return token(3L + studentId, "STUDENT", studentId, null);
    }

    private RemoteSessionResponse session(long id, String title, long subjectId, String subjectCode, String subjectName,
                                          long groupId, String groupName, long professorId, String room,
                                          LocalDate date, LocalTime start, LocalTime end) {
        return new RemoteSessionResponse(id, title, subjectId, subjectCode, subjectName, groupId, groupName,
                professorId, room, date, start, end);
    }

    private RemoteStudentResponse student(long id, String number, String firstName, String lastName, Long groupId) {
        return new RemoteStudentResponse(id, number, firstName, lastName, number.toLowerCase() + "@campusflow.com",
                "+336000000" + number.substring(Math.max(0, number.length() - 2)), LocalDate.of(2004, 1, 15), groupId);
    }

    @BeforeEach
    void stubRemoteServices() {
        when(academicClient.getSession(1L)).thenReturn(session(1L, "Seance 1 - Spring Boot Fundamentals", 1L, "SPRING",
                "Java EE & Spring Boot", 1L, "L2-INFO-A", 1L, "A101", LocalDate.of(2026, 12, 14),
                LocalTime.of(8, 0), LocalTime.of(10, 0)));
        when(academicClient.getSession(2L)).thenReturn(session(2L, "Seance 2 - Spring Data JPA", 1L, "SPRING",
                "Java EE & Spring Boot", 1L, "L2-INFO-A", 1L, "A101", LocalDate.of(2026, 12, 16),
                LocalTime.of(8, 0), LocalTime.of(10, 0)));
        when(academicClient.getSession(3L)).thenReturn(session(3L, "Seance 1 - Bases de donnees avancees", 2L, "DBA",
                "Bases de donnees avancees", 2L, "L2-INFO-B", 2L, "B202", LocalDate.of(2026, 12, 15),
                LocalTime.of(10, 0), LocalTime.of(12, 0)));
        when(academicClient.getSession(4L)).thenReturn(session(4L, "Seance 1 - Reseaux et Securite", 3L, "RES",
                "Reseaux et Securite", 1L, "L2-INFO-A", 1L, "C303", LocalDate.of(2026, 12, 18),
                LocalTime.of(14, 0), LocalTime.of(16, 0)));
        when(academicClient.getSession(99L)).thenReturn(session(99L, "Seance 99 - Nouvelle seance", 1L, "SPRING",
                "Java EE & Spring Boot", 1L, "L2-INFO-A", 1L, "A101", LocalDate.of(2027, 1, 15),
                LocalTime.of(8, 0), LocalTime.of(10, 0)));
        when(academicClient.getSession(98L)).thenReturn(session(98L, "Seance 98 - Autre seance", 1L, "SPRING",
                "Java EE & Spring Boot", 1L, "L2-INFO-A", 1L, "A101", LocalDate.of(2027, 1, 16),
                LocalTime.of(8, 0), LocalTime.of(10, 0)));

        when(studentClient.getStudent(99L)).thenReturn(student(99L, "ETU099", "Nina", "Test", 1L));
        when(studentClient.getStudent(98L)).thenReturn(student(98L, "ETU098", "Paul", "Test", 1L));
        when(studentClient.getStudent(4L)).thenReturn(student(4L, "ETU004", "Omar", "Haddad", 2L));
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/attendance")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/attendance/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/attendance/stats/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/attendance").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":1,\"sessionId\":1,\"status\":\"PRESENT\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void roleBasedAccessIsEnforcedOnEndpoints() throws Exception {
        String validPayload = "{\"studentId\":99,\"sessionId\":99,\"status\":\"PRESENT\"}";

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content(validPayload))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1))
                        .contentType(MediaType.APPLICATION_JSON).content(validPayload))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/attendance/stats/summary").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/stats/by-group").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/stats/at-risk").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/stats/at-risk").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/attendance/course/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/group/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/attendance/session/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PRESENT\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/attendance/1/excuse").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"justificationId\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    void adminListsAndConsultsSeededAttendance() throws Exception {
        mockMvc.perform(get("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(11)))
                .andExpect(jsonPath("$[0].id").value(11))
                .andExpect(jsonPath("$[0].studentId").value(3))
                .andExpect(jsonPath("$[0].sessionId").value(4))
                .andExpect(jsonPath("$[0].subjectId").value(3))
                .andExpect(jsonPath("$[0].groupId").value(1))
                .andExpect(jsonPath("$[0].sessionDate").value("2026-12-18"))
                .andExpect(jsonPath("$[0].status").value("PRESENT"))
                .andExpect(jsonPath("$[0].recordedBy").value(1))
                .andExpect(jsonPath("$[1].id").value(10))
                .andExpect(jsonPath("$[2].id").value(9))
                .andExpect(jsonPath("$[3].id").value(6))
                .andExpect(jsonPath("$[3].status").value("LATE"))
                .andExpect(jsonPath("$[3].note").value("Retard de 15 minutes"))
                .andExpect(jsonPath("$[3].recordedBy").value(1))
                .andExpect(jsonPath("$[6].id").value(8))
                .andExpect(jsonPath("$[6].recordedBy").value(2))
                .andExpect(jsonPath("$[10].id").value(1));

        mockMvc.perform(get("/api/attendance/9").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXCUSED"))
                .andExpect(jsonPath("$.justificationId").value(1))
                .andExpect(jsonPath("$.note").value("Absence justifiee (justificatif 1)"));

        mockMvc.perform(get("/api/attendance/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Attendance not found with id 999"));
    }

    @Test
    @Order(4)
    void statisticsAreComputedFromStoredRecords() throws Exception {
        mockMvc.perform(get("/api/attendance/stats/summary").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(11))
                .andExpect(jsonPath("$.present").value(5))
                .andExpect(jsonPath("$.late").value(1))
                .andExpect(jsonPath("$.absent").value(4))
                .andExpect(jsonPath("$.excused").value(1))
                .andExpect(jsonPath("$.presenceRate").value(54.55))
                .andExpect(jsonPath("$.absenceRate").value(36.36))
                .andExpect(jsonPath("$.justifiedAbsenceRate").value(9.09))
                .andExpect(jsonPath("$.thresholdPercent").value(25.0));

        mockMvc.perform(get("/api/attendance/stats/summary").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(11));

        mockMvc.perform(get("/api/attendance/stats/summary")
                        .param("from", "2026-12-16").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(6))
                .andExpect(jsonPath("$.present").value(2))
                .andExpect(jsonPath("$.late").value(1))
                .andExpect(jsonPath("$.absent").value(2))
                .andExpect(jsonPath("$.excused").value(1))
                .andExpect(jsonPath("$.presenceRate").value(50.0))
                .andExpect(jsonPath("$.absenceRate").value(33.33))
                .andExpect(jsonPath("$.justifiedAbsenceRate").value(16.67));

        mockMvc.perform(get("/api/attendance/stats/summary")
                        .param("from", "2026-12-18").param("to", "2026-12-14")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        mockMvc.perform(get("/api/attendance/stats/at-risk").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].studentId").value(2))
                .andExpect(jsonPath("$[0].absenceRate").value(100.0))
                .andExpect(jsonPath("$[0].atRisk").value(true))
                .andExpect(jsonPath("$[1].studentId").value(5))
                .andExpect(jsonPath("$[1].atRisk").value(true));

        mockMvc.perform(get("/api/attendance/stats/by-student").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].studentId").value(2))
                .andExpect(jsonPath("$[0].totalSessions").value(3))
                .andExpect(jsonPath("$[0].absent").value(3))
                .andExpect(jsonPath("$[0].atRisk").value(true))
                .andExpect(jsonPath("$[1].studentId").value(5))
                .andExpect(jsonPath("$[2].studentId").value(1))
                .andExpect(jsonPath("$[2].atRisk").value(false))
                .andExpect(jsonPath("$[3].studentId").value(3))
                .andExpect(jsonPath("$[4].studentId").value(4));

        mockMvc.perform(get("/api/attendance/stats/by-group").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].groupId").value(1))
                .andExpect(jsonPath("$[0].total").value(9))
                .andExpect(jsonPath("$[0].present").value(4))
                .andExpect(jsonPath("$[0].late").value(1))
                .andExpect(jsonPath("$[0].absent").value(3))
                .andExpect(jsonPath("$[0].excused").value(1))
                .andExpect(jsonPath("$[0].presenceRate").value(55.56))
                .andExpect(jsonPath("$[0].absenceRate").value(33.33))
                .andExpect(jsonPath("$[0].justifiedAbsenceRate").value(11.11))
                .andExpect(jsonPath("$[1].groupId").value(2))
                .andExpect(jsonPath("$[1].total").value(2))
                .andExpect(jsonPath("$[1].presenceRate").value(50.0))
                .andExpect(jsonPath("$[1].absenceRate").value(50.0))
                .andExpect(jsonPath("$[1].justifiedAbsenceRate").value(0.0));

        mockMvc.perform(get("/api/attendance/stats/by-subject").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].subjectId").value(1))
                .andExpect(jsonPath("$[0].total").value(6))
                .andExpect(jsonPath("$[0].present").value(3))
                .andExpect(jsonPath("$[0].late").value(1))
                .andExpect(jsonPath("$[0].absent").value(2))
                .andExpect(jsonPath("$[0].presenceRate").value(66.67))
                .andExpect(jsonPath("$[0].absenceRate").value(33.33))
                .andExpect(jsonPath("$[1].subjectId").value(2))
                .andExpect(jsonPath("$[1].total").value(2))
                .andExpect(jsonPath("$[1].presenceRate").value(50.0))
                .andExpect(jsonPath("$[2].subjectId").value(3))
                .andExpect(jsonPath("$[2].total").value(3))
                .andExpect(jsonPath("$[2].present").value(1))
                .andExpect(jsonPath("$[2].excused").value(1))
                .andExpect(jsonPath("$[2].presenceRate").value(33.33))
                .andExpect(jsonPath("$[2].absenceRate").value(33.33))
                .andExpect(jsonPath("$[2].justifiedAbsenceRate").value(33.33));

        mockMvc.perform(get("/api/attendance/student/1/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.totalSessions").value(3))
                .andExpect(jsonPath("$.present").value(2))
                .andExpect(jsonPath("$.late").value(0))
                .andExpect(jsonPath("$.absent").value(0))
                .andExpect(jsonPath("$.excused").value(1))
                .andExpect(jsonPath("$.presenceRate").value(66.67))
                .andExpect(jsonPath("$.absenceRate").value(0.0))
                .andExpect(jsonPath("$.justifiedAbsenceRate").value(33.33))
                .andExpect(jsonPath("$.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.atRisk").value(false));

        mockMvc.perform(get("/api/attendance/student/2/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own attendance records"));

        mockMvc.perform(get("/api/attendance/student/2/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(3))
                .andExpect(jsonPath("$.absent").value(3))
                .andExpect(jsonPath("$.presenceRate").value(0.0))
                .andExpect(jsonPath("$.absenceRate").value(100.0))
                .andExpect(jsonPath("$.justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$.atRisk").value(true));

        mockMvc.perform(get("/api/attendance/student/4/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(1))
                .andExpect(jsonPath("$.present").value(1))
                .andExpect(jsonPath("$.presenceRate").value(100.0))
                .andExpect(jsonPath("$.atRisk").value(false));
    }

    @Test
    @Order(5)
    void readEndpointsEnforceOwnershipAndExposeFilters() throws Exception {
        mockMvc.perform(get("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.status").value("PRESENT"));

        mockMvc.perform(get("/api/attendance/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own attendance records"));

        mockMvc.perform(get("/api/attendance/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(2));

        mockMvc.perform(get("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));

        mockMvc.perform(get("/api/attendance/7").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only consult attendance records of your own sessions"));

        mockMvc.perform(get("/api/attendance/7").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor2Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(3));

        mockMvc.perform(get("/api/attendance/student/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(9))
                .andExpect(jsonPath("$[0].sessionDate").value("2026-12-18"))
                .andExpect(jsonPath("$[1].id").value(4))
                .andExpect(jsonPath("$[2].id").value(1));

        mockMvc.perform(get("/api/attendance/student/1/history").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/attendance/student/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/attendance/student/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/attendance/student/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken(1)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/attendance/course/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].id").value(6));

        mockMvc.perform(get("/api/attendance/group/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(9)));

        mockMvc.perform(get("/api/attendance/session/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[2].id").value(3));

        mockMvc.perform(get("/api/attendance/session/3").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor2Token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[1].id").value(8));
    }

    @Test
    @Order(6)
    void validationAndRemoteErrorsAreHandled() throws Exception {
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.studentId").exists())
                .andExpect(jsonPath("$.fieldErrors.sessionId").exists())
                .andExpect(jsonPath("$.fieldErrors.status").exists());

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":99,\"status\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or unreadable JSON request body"));

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":99,\"status\":\"PRESENT\",\"note\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.note").exists());

        mockMvc.perform(put("/api/attendance/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INVALID\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or unreadable JSON request body"));

        when(academicClient.getSession(999L)).thenThrow(new RemoteResourceNotFoundException("Session not found with id 999"));
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":999,\"status\":\"PRESENT\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Session not found with id 999"));

        when(studentClient.getStudent(998L)).thenThrow(new RemoteResourceNotFoundException("Student not found with id 998"));
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":998,\"sessionId\":99,\"status\":\"PRESENT\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Student not found with id 998"));
    }

    @Test
    @Order(7)
    void professorRecordsAttendanceAndDuplicateIsRejected() throws Exception {
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor2Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":1,\"status\":\"PRESENT\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Professor 2 is not authorized to record attendance for session 1"));

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":4,\"sessionId\":99,\"status\":\"PRESENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Student Omar Haddad (id 4) does not belong to the group of session 99"));

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":99,\"status\":\"PRESENT\",\"note\":\"   \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.studentId").value(99))
                .andExpect(jsonPath("$.sessionId").value(99))
                .andExpect(jsonPath("$.subjectId").value(1))
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.sessionDate").value("2027-01-15"))
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.note").doesNotExist())
                .andExpect(jsonPath("$.recordedBy").value(1))
                .andExpect(jsonPath("$.justificationId").doesNotExist())
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdPresentId = node.get("id").asLong();
                });

        assertEquals(12L, createdPresentId);

        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":99,\"sessionId\":99,\"status\":\"LATE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Attendance already recorded for student 99 and session 99"));

        verifyNoInteractions(eventPublisher);
    }

    @Test
    @Order(8)
    void recordingAnAbsencePublishesAttendanceCreatedEvent() throws Exception {
        mockMvc.perform(post("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentId\":98,\"sessionId\":98,\"status\":\"ABSENT\",\"note\":\"Absence constatee\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.studentId").value(98))
                .andExpect(jsonPath("$.sessionId").value(98))
                .andExpect(jsonPath("$.subjectId").value(1))
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.sessionDate").value("2027-01-16"))
                .andExpect(jsonPath("$.status").value("ABSENT"))
                .andExpect(jsonPath("$.note").value("Absence constatee"))
                .andExpect(jsonPath("$.recordedBy").value(1))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdAbsentId = node.get("id").asLong();
                });

        assertEquals(13L, createdAbsentId);

        ArgumentCaptor<AttendanceCreatedEvent> captor = ArgumentCaptor.forClass(AttendanceCreatedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());

        AttendanceCreatedEvent event = captor.getValue();
        assertNotNull(event.eventId());
        assertEquals(EventTopology.ATTENDANCE_CREATED_ROUTING_KEY, event.routingKey());
        assertEquals(13L, event.attendanceId());
        assertEquals(98L, event.studentId());
        assertEquals("Paul Test", event.studentName());
        assertEquals(98L, event.sessionId());
        assertEquals("Seance 98 - Autre seance", event.sessionTitle());
        assertEquals(LocalDate.of(2027, 1, 16), event.sessionDate());
        assertEquals("ABSENT", event.status());
        assertTrue(event.atRisk());
        assertEquals(100.0, event.absenceRate());
        assertEquals(25.0, event.thresholdPercent());
        assertNotNull(event.occurredAt());
    }

    @Test
    @Order(9)
    void statisticsReflectNewlyStoredRecords() throws Exception {
        mockMvc.perform(get("/api/attendance/stats/summary").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(13))
                .andExpect(jsonPath("$.present").value(6))
                .andExpect(jsonPath("$.late").value(1))
                .andExpect(jsonPath("$.absent").value(5))
                .andExpect(jsonPath("$.excused").value(1))
                .andExpect(jsonPath("$.presenceRate").value(53.85))
                .andExpect(jsonPath("$.absenceRate").value(38.46))
                .andExpect(jsonPath("$.justifiedAbsenceRate").value(7.69));

        mockMvc.perform(get("/api/attendance/stats/at-risk").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].studentId").value(2))
                .andExpect(jsonPath("$[1].studentId").value(5))
                .andExpect(jsonPath("$[2].studentId").value(98))
                .andExpect(jsonPath("$[2].totalSessions").value(1))
                .andExpect(jsonPath("$[2].absenceRate").value(100.0));

        mockMvc.perform(get("/api/attendance/stats/by-student").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].studentId").value(2))
                .andExpect(jsonPath("$[1].studentId").value(5))
                .andExpect(jsonPath("$[2].studentId").value(98))
                .andExpect(jsonPath("$[3].studentId").value(1))
                .andExpect(jsonPath("$[4].studentId").value(3))
                .andExpect(jsonPath("$[5].studentId").value(4))
                .andExpect(jsonPath("$[6].studentId").value(99))
                .andExpect(jsonPath("$[6].present").value(1))
                .andExpect(jsonPath("$[6].atRisk").value(false));

        mockMvc.perform(get("/api/attendance/student/98/stats").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(1))
                .andExpect(jsonPath("$.absent").value(1))
                .andExpect(jsonPath("$.atRisk").value(true));

        mockMvc.perform(get("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(13)))
                .andExpect(jsonPath("$[0].id").value(13))
                .andExpect(jsonPath("$[1].id").value(12));
    }

    @Test
    @Order(10)
    void updatesRespectOwnershipAndNotifyWhenStatusBecomesAbsent() throws Exception {
        mockMvc.perform(put("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professor2Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LATE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only the professor assigned to this session can modify its attendance records"));

        clearInvocations(eventPublisher);
        mockMvc.perform(put("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LATE\",\"note\":\"Retard de 5 minutes\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LATE"))
                .andExpect(jsonPath("$.note").value("Retard de 5 minutes"));
        verifyNoInteractions(eventPublisher);

        clearInvocations(eventPublisher);
        mockMvc.perform(put("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ABSENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ABSENT"))
                .andExpect(jsonPath("$.note").doesNotExist());

        ArgumentCaptor<AttendanceStatusChangedEvent> captor = ArgumentCaptor.forClass(AttendanceStatusChangedEvent.class);
        verify(eventPublisher, times(1)).publishAfterCommit(captor.capture());
        AttendanceStatusChangedEvent event = captor.getValue();
        assertEquals(EventTopology.ATTENDANCE_STATUS_CHANGED_ROUTING_KEY, event.routingKey());
        assertEquals("LATE", event.previousStatus());
        assertEquals("ABSENT", event.newStatus());
        assertEquals(99L, event.studentId());
        assertEquals("Nina Test", event.studentName());
        assertEquals(99L, event.sessionId());
        assertEquals("Seance 99 - Nouvelle seance", event.sessionTitle());
        assertTrue(event.atRisk());
        assertEquals(100.0, event.absenceRate());
        assertEquals(25.0, event.thresholdPercent());

        clearInvocations(eventPublisher);
        mockMvc.perform(put("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PRESENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PRESENT"));
        verifyNoInteractions(eventPublisher);

        mockMvc.perform(put("/api/attendance/" + createdAbsentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"EXCUSED\",\"note\":\"Absence justifiee\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXCUSED"))
                .andExpect(jsonPath("$.note").value("Absence justifiee"));

        mockMvc.perform(put("/api/attendance/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PRESENT\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Attendance not found with id 999"));
    }

    @Test
    @Order(11)
    void excuseEndpointMarksAbsenceAsExcusedIdempotently() throws Exception {
        mockMvc.perform(put("/api/attendance/2/excuse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professor1Token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"justificationId\":77}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/attendance/2/excuse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"justificationId\":77}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXCUSED"))
                .andExpect(jsonPath("$.justificationId").value(77));

        mockMvc.perform(put("/api/attendance/2/excuse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXCUSED"))
                .andExpect(jsonPath("$.justificationId").value(77));

        mockMvc.perform(get("/api/attendance/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXCUSED"))
                .andExpect(jsonPath("$.justificationId").value(77));

        mockMvc.perform(put("/api/attendance/999/excuse")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"justificationId\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Attendance not found with id 999"));

        mockMvc.perform(get("/api/attendance/stats/summary").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(13))
                .andExpect(jsonPath("$.excused").value(3))
                .andExpect(jsonPath("$.absent").value(3));
    }

    @Test
    @Order(12)
    void adminDeletesAttendance() throws Exception {
        mockMvc.perform(delete("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/attendance/" + createdPresentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/attendance").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(12)));
    }
}
