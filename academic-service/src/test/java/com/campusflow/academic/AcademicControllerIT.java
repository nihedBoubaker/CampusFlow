package com.campusflow.academic;

import com.campusflow.academic.client.ProfessorClient;
import com.campusflow.academic.client.RemoteProfessorResponse;
import com.campusflow.academic.client.RemoteStudentResponse;
import com.campusflow.academic.client.StudentClient;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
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
class AcademicControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private ProfessorClient professorClient;
    @MockitoBean
    private StudentClient studentClient;

    private static long createdSessionId;
    private static long createdGroupId;
    private static long createdSubjectId;
    private static long createdClassId;
    private static long createdDepartmentId;

    private String token(long userId, String role, Long studentId, Long professorId) {
        return jwtService.generateToken(new AuthenticatedUser(userId, "user" + userId + "@campusflow.com", role, studentId, professorId));
    }

    private String adminToken() {
        return token(1L, "ADMIN", null, null);
    }

    private String professorToken() {
        return token(2L, "PROFESSOR", null, 1L);
    }

    private String studentToken() {
        return token(4L, "STUDENT", 1L, null);
    }

    @BeforeEach
    void stubProfessors() {
        when(professorClient.getProfessor(1L)).thenReturn(new RemoteProfessorResponse(
                1L, "MART001", "Sophie", "Martin", "sophie.martin@campusflow.com", "+33611111111", 1L, Set.of(1L, 3L)));
        when(professorClient.getProfessor(2L)).thenReturn(new RemoteProfessorResponse(
                2L, "BEN001", "Karim", "Benali", "karim.benali@campusflow.com", "+33622222222", 1L, Set.of(2L)));
    }

    private String sessionPayload(String title, long subjectId, long groupId, long professorId, String room,
                                  String date, String start, String end) {
        return "{\"title\":\"" + title + "\",\"subjectId\":" + subjectId + ",\"groupId\":" + groupId
                + ",\"professorId\":" + professorId + ",\"room\":\"" + room + "\",\"date\":\"" + date
                + "\",\"startTime\":\"" + start + "\",\"endTime\":\"" + end + "\"}";
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/sessions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/groups")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/subjects")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/departments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/classes")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/sessions/timetable").param("groupId", "1")).andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void studentCanReadEnrichedSessionsWithFilters() throws Exception {
        mockMvc.perform(get("/api/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].title").value("Seance 1 - Spring Boot Fundamentals"))
                .andExpect(jsonPath("$[0].subjectId").value(1))
                .andExpect(jsonPath("$[0].subjectCode").value("SPRING"))
                .andExpect(jsonPath("$[0].subjectName").value("Java EE & Spring Boot"))
                .andExpect(jsonPath("$[0].groupId").value(1))
                .andExpect(jsonPath("$[0].groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$[0].professorId").value(1))
                .andExpect(jsonPath("$[0].room").value("A101"))
                .andExpect(jsonPath("$[0].date").value("2026-12-14"))
                .andExpect(jsonPath("$[0].startTime").value("08:00:00"))
                .andExpect(jsonPath("$[0].endTime").value("10:00:00"))
                .andExpect(jsonPath("$[1].id").value(3))
                .andExpect(jsonPath("$[2].id").value(2))
                .andExpect(jsonPath("$[3].id").value(4));

        mockMvc.perform(get("/api/sessions").param("professorId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/sessions").param("groupId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].subjectCode").value("DBA"));

        mockMvc.perform(get("/api/sessions").param("subjectId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3));

        mockMvc.perform(get("/api/sessions/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Seance 1 - Spring Boot Fundamentals"));

        mockMvc.perform(get("/api/sessions/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Session not found with id 999"));

        mockMvc.perform(get("/api/sessions/professor/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/sessions/group/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/sessions/subject/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    @Order(3)
    void studentCanReadGroupsSubjectsDepartmentsClassesAndGroupMembers() throws Exception {
        mockMvc.perform(get("/api/groups").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/groups").param("classId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/groups").param("className", "L2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/groups/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("L2-INFO-A"))
                .andExpect(jsonPath("$.capacity").value(30))
                .andExpect(jsonPath("$.classId").value(1))
                .andExpect(jsonPath("$.className").value("L2 Informatique"))
                .andExpect(jsonPath("$.classLevel").value("L2"))
                .andExpect(jsonPath("$.departmentId").value(1));

        mockMvc.perform(get("/api/groups/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Group not found with id 999"));

        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                new RemoteStudentResponse(1L, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", "+33601020304", LocalDate.of(2004, 3, 12), 1L),
                new RemoteStudentResponse(2L, "ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", "+33602030405", LocalDate.of(2003, 11, 5), 1L)));
        mockMvc.perform(get("/api/groups/1/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.className").value("L2 Informatique"))
                .andExpect(jsonPath("$.studentCount").value(2))
                .andExpect(jsonPath("$.students", hasSize(2)))
                .andExpect(jsonPath("$.students[0].studentNumber").value("ETU001"));

        mockMvc.perform(get("/api/groups/999/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/subjects").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].code").value("DBA"))
                .andExpect(jsonPath("$[1].code").value("RES"))
                .andExpect(jsonPath("$[2].code").value("SPRING"));

        mockMvc.perform(get("/api/subjects").param("departmentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));

        mockMvc.perform(get("/api/subjects/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SPRING"))
                .andExpect(jsonPath("$.name").value("Java EE & Spring Boot"))
                .andExpect(jsonPath("$.credits").value(6))
                .andExpect(jsonPath("$.departmentId").value(1))
                .andExpect(jsonPath("$.departmentName").value("Informatique"))
                .andExpect(jsonPath("$.professorIds", containsInAnyOrder(1)));

        mockMvc.perform(get("/api/subjects/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/subjects/1/professors").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].lastName").value("Martin"));

        mockMvc.perform(get("/api/departments").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].code").value("INFO"));

        mockMvc.perform(get("/api/departments/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Informatique"));

        mockMvc.perform(get("/api/departments/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/classes").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("L2 Informatique"));

        mockMvc.perform(get("/api/classes").param("departmentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/classes/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("L2 Informatique"))
                .andExpect(jsonPath("$.level").value("L2"))
                .andExpect(jsonPath("$.departmentName").value("Informatique"));

        mockMvc.perform(get("/api/classes/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(4)
    void nonAdminRolesCannotWriteAcademicResources() throws Exception {
        String sessionBody = sessionPayload("Forbidden", 1, 1, 1, "Z999", "2027-02-01", "08:00:00", "10:00:00");

        mockMvc.perform(post("/api/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken())
                        .contentType(MediaType.APPLICATION_JSON).content(sessionBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(sessionBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/sessions/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON).content(sessionBody))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/sessions/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"capacity\":10,\"classId\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/subjects").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"X\",\"name\":\"X\",\"departmentId\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/departments").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"X\",\"name\":\"X\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/classes").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"level\":\"L1\",\"departmentId\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(5)
    void sessionValidationErrorsReturn400() throws Exception {
        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"date\":\"2027-01-10\",\"startTime\":\"08:00:00\",\"endTime\":\"10:00:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.subjectId").exists())
                .andExpect(jsonPath("$.fieldErrors.groupId").exists())
                .andExpect(jsonPath("$.fieldErrors.professorId").exists());

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Bad date\",\"subjectId\":1,\"groupId\":1,\"professorId\":1,\"date\":\"not-a-date\",\"startTime\":\"08:00:00\",\"endTime\":\"10:00:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or unreadable JSON request body"));
    }

    @Test
    @Order(6)
    void sessionBusinessRuleViolationsAreRejected() throws Exception {
        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Not assigned", 1, 1, 2, "Z100", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Professor Karim Benali (id 2) is not assigned to subject SPRING"));

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Unknown professor", 1, 1, 99, "Z100", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Professor not found with id 99"));

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Unknown group", 1, 99, 1, "Z100", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Group not found with id 99"));

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Invalid times", 1, 1, 1, "Z100", "2027-01-10", "10:00:00", "10:00:00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Session end time must be after start time"));
    }

    @Test
    @Order(7)
    void adminCreatesSession() throws Exception {
        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload(" Seance 5 - Architecture ", 1, 1, 1, " Z101 ", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.title").value("Seance 5 - Architecture"))
                .andExpect(jsonPath("$.subjectCode").value("SPRING"))
                .andExpect(jsonPath("$.groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.professorId").value(1))
                .andExpect(jsonPath("$.room").value("Z101"))
                .andExpect(jsonPath("$.date").value("2027-01-10"))
                .andExpect(jsonPath("$.startTime").value("08:00:00"))
                .andExpect(jsonPath("$.endTime").value("10:00:00"))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdSessionId = node.get("id").asLong();
                });

        assertEquals(5L, createdSessionId);
        verify(professorClient).getProfessor(1L);
    }

    @Test
    @Order(8)
    void sessionConflictDetectionReturns409() throws Exception {
        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Prof conflict", 1, 2, 1, "Z102", "2027-01-10", "09:00:00", "11:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Schedule conflict: professor 1")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("(id 5)")));

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Group conflict", 2, 1, 2, "Z103", "2027-01-10", "09:00:00", "11:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Schedule conflict: group 1")));

        mockMvc.perform(post("/api/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Room conflict", 2, 2, 2, "Z101", "2027-01-10", "09:00:00", "11:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Schedule conflict: room 'Z101'")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("(id 5)")));
    }

    @Test
    @Order(9)
    void adminUpdatesSessionAndDetectsConflicts() throws Exception {
        mockMvc.perform(put("/api/sessions/" + createdSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Seance 5 - Mise a jour", 1, 1, 1, "Z105", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.title").value("Seance 5 - Mise a jour"))
                .andExpect(jsonPath("$.room").value("Z105"));

        mockMvc.perform(put("/api/sessions/" + createdSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Move into conflict", 1, 1, 1, "Z101", "2026-12-14", "08:00:00", "10:00:00")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("professor 1")));

        mockMvc.perform(put("/api/sessions/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sessionPayload("Unknown", 1, 1, 1, "Z101", "2027-01-10", "08:00:00", "10:00:00")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Session not found with id 999"));
    }

    @Test
    @Order(10)
    void adminDeletesSession() throws Exception {
        mockMvc.perform(delete("/api/sessions/" + createdSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/sessions/" + createdSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/sessions/" + createdSessionId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/sessions").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)));
    }

    @Test
    @Order(11)
    void adminCreatesGroupAndValidationRulesApply() throws Exception {
        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" L2-INFO-C \",\"capacity\":30,\"classId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("L2-INFO-C"))
                .andExpect(jsonPath("$.capacity").value(30))
                .andExpect(jsonPath("$.classId").value(1))
                .andExpect(jsonPath("$.className").value("L2 Informatique"))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdGroupId = node.get("id").asLong();
                });

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"l2-info-c\",\"capacity\":30,\"classId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A group named 'l2-info-c' already exists in this class"));

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"NEW-GROUP\",\"capacity\":30,\"classId\":99}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Class not found with id 99"));

        mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"capacity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.capacity").exists())
                .andExpect(jsonPath("$.fieldErrors.classId").exists());
    }

    @Test
    @Order(12)
    void adminUpdatesGroupAndDetectsNameCollisions() throws Exception {
        mockMvc.perform(put("/api/groups/" + createdGroupId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"L2-INFO-D\",\"capacity\":25,\"classId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("L2-INFO-D"))
                .andExpect(jsonPath("$.capacity").value(25));

        mockMvc.perform(put("/api/groups/" + createdGroupId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"L2-INFO-A\",\"capacity\":25,\"classId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A group named 'L2-INFO-A' already exists in this class"));

        mockMvc.perform(put("/api/groups/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"capacity\":25,\"classId\":1}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(13)
    void groupDeletionIsBlockedBySessionsOrStudents() throws Exception {
        when(studentClient.getStudentsByGroup(3L)).thenReturn(List.of(
                new RemoteStudentResponse(6L, "ETU006", "Thomas", "Petit", "thomas.petit@campusflow.com", "+33606070809", LocalDate.of(2002, 12, 8), 3L)));

        mockMvc.perform(delete("/api/groups/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Group cannot be deleted because course sessions are scheduled for it"));

        mockMvc.perform(delete("/api/groups/3").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Group cannot be deleted because 1 student(s) are assigned to it"));

        when(studentClient.getStudentsByGroup(createdGroupId)).thenReturn(List.of());
        mockMvc.perform(delete("/api/groups/" + createdGroupId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/groups/" + createdGroupId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/groups/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/groups").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    @Order(14)
    void adminManagesSubjectsAndProfessorAssignments() throws Exception {
        mockMvc.perform(post("/api/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\" algo \",\"name\":\" Algorithmique \",\"description\":\" Cours \",\"credits\":5,\"departmentId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("ALGO"))
                .andExpect(jsonPath("$.name").value("Algorithmique"))
                .andExpect(jsonPath("$.description").value("Cours"))
                .andExpect(jsonPath("$.credits").value(5))
                .andExpect(jsonPath("$.departmentId").value(1))
                .andExpect(jsonPath("$.professorIds", hasSize(0)))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdSubjectId = node.get("id").asLong();
                });

        mockMvc.perform(post("/api/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"algo\",\"name\":\"Duplicate\",\"departmentId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A subject with code 'ALGO' already exists"));

        mockMvc.perform(post("/api/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\",\"name\":\"Missing\",\"departmentId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.code").exists());

        mockMvc.perform(put("/api/subjects/" + createdSubjectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"ALGO\",\"name\":\"Algorithmique avancee\",\"credits\":4,\"departmentId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Algorithmique avancee"))
                .andExpect(jsonPath("$.credits").value(4));

        mockMvc.perform(put("/api/subjects/" + createdSubjectId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"SPRING\",\"name\":\"Duplicate\",\"departmentId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A subject with code 'SPRING' already exists"));

        mockMvc.perform(put("/api/subjects/" + createdSubjectId + "/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professorIds", containsInAnyOrder(1)));

        mockMvc.perform(put("/api/subjects/" + createdSubjectId + "/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Professor with id 1 is already assigned to subject ALGO"));

        mockMvc.perform(put("/api/subjects/" + createdSubjectId + "/professors/99")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Professor not found with id 99"));

        mockMvc.perform(get("/api/subjects/" + createdSubjectId + "/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].firstName").value("Sophie"));

        mockMvc.perform(delete("/api/subjects/" + createdSubjectId + "/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.professorIds", hasSize(0)));

        mockMvc.perform(delete("/api/subjects/" + createdSubjectId + "/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Professor with id 1 is not assigned to subject ALGO"));

        mockMvc.perform(delete("/api/subjects/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Subject cannot be deleted because course sessions are scheduled for it"));

        mockMvc.perform(delete("/api/subjects/" + createdSubjectId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/subjects/" + createdSubjectId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(15)
    void adminManagesClassesAndDepartmentsWithDeletionProtection() throws Exception {
        mockMvc.perform(post("/api/classes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\" M1 Informatique \",\"level\":\" M1 \",\"departmentId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("M1 Informatique"))
                .andExpect(jsonPath("$.level").value("M1"))
                .andExpect(jsonPath("$.departmentId").value(1))
                .andExpect(jsonPath("$.departmentName").value("Informatique"))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdClassId = node.get("id").asLong();
                });

        mockMvc.perform(post("/api/classes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"m1 informatique\",\"level\":\"M1\",\"departmentId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A class with name 'm1 informatique' already exists"));

        mockMvc.perform(post("/api/classes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"level\":\"\",\"departmentId\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.level").exists());

        mockMvc.perform(put("/api/classes/" + createdClassId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"M1 Informatique Avancee\",\"level\":\"M1\",\"departmentId\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("M1 Informatique Avancee"));

        mockMvc.perform(delete("/api/classes/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Class cannot be deleted because it still contains groups"));

        mockMvc.perform(delete("/api/classes/" + createdClassId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/classes/" + createdClassId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\" math \",\"name\":\" Mathematiques \",\"description\":\" Departement de maths \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MATH"))
                .andExpect(jsonPath("$.name").value("Mathematiques"))
                .andExpect(jsonPath("$.description").value("Departement de maths"))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdDepartmentId = node.get("id").asLong();
                });

        mockMvc.perform(post("/api/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MATH\",\"name\":\"Duplicate\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A department with code 'MATH' already exists"));

        mockMvc.perform(post("/api/departments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\",\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.code").exists())
                .andExpect(jsonPath("$.fieldErrors.name").exists());

        mockMvc.perform(put("/api/departments/" + createdDepartmentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"MATH\",\"name\":\"Mathematiques appliquees\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mathematiques appliquees"));

        mockMvc.perform(delete("/api/departments/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Department cannot be deleted because it still contains classes or subjects"));

        mockMvc.perform(delete("/api/departments/" + createdDepartmentId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/departments/" + createdDepartmentId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(16)
    void authenticatedUsersCanReadTimetablesGroupedByDay() throws Exception {
        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "1").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.from").value("2026-12-14"))
                .andExpect(jsonPath("$.to").value("2026-12-18"))
                .andExpect(jsonPath("$.totalSessions").value(3))
                .andExpect(jsonPath("$.days", hasSize(3)))
                .andExpect(jsonPath("$.days[0].date").value("2026-12-14"))
                .andExpect(jsonPath("$.days[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.days[0].sessions", hasSize(1)))
                .andExpect(jsonPath("$.days[0].sessions[0].id").value(1))
                .andExpect(jsonPath("$.days[1].date").value("2026-12-16"))
                .andExpect(jsonPath("$.days[1].dayOfWeek").value("WEDNESDAY"))
                .andExpect(jsonPath("$.days[1].sessions[0].id").value(2))
                .andExpect(jsonPath("$.days[2].date").value("2026-12-18"))
                .andExpect(jsonPath("$.days[2].dayOfWeek").value("FRIDAY"))
                .andExpect(jsonPath("$.days[2].sessions[0].id").value(4));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "1").param("from", "2026-12-15").param("to", "2026-12-16")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(1))
                .andExpect(jsonPath("$.days", hasSize(1)))
                .andExpect(jsonPath("$.days[0].date").value("2026-12-16"))
                .andExpect(jsonPath("$.days[0].sessions[0].id").value(2));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("professorId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").doesNotExist())
                .andExpect(jsonPath("$.groupName").doesNotExist())
                .andExpect(jsonPath("$.professorId").value(2))
                .andExpect(jsonPath("$.totalSessions").value(1))
                .andExpect(jsonPath("$.days", hasSize(1)))
                .andExpect(jsonPath("$.days[0].date").value("2026-12-15"))
                .andExpect(jsonPath("$.days[0].dayOfWeek").value("TUESDAY"))
                .andExpect(jsonPath("$.days[0].sessions[0].id").value(3));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "1").param("professorId", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(3))
                .andExpect(jsonPath("$.days", hasSize(3)));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "1").param("professorId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(0))
                .andExpect(jsonPath("$.days", hasSize(0)));

        mockMvc.perform(get("/api/sessions/timetable")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("At least one of groupId or professorId is required for a timetable"));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "1").param("from", "2026-12-18").param("to", "2026-12-14")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Timetable start date must not be after end date"));

        mockMvc.perform(get("/api/sessions/timetable")
                        .param("groupId", "999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Group not found with id 999"));
    }
}
