package com.campusflow.student;

import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.student.client.AcademicClient;
import com.campusflow.student.client.RemoteGroupResponse;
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

import java.util.List;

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
class StudentControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private AcademicClient academicClient;

    private static long createdStudentId;

    private String token(long userId, String role, Long studentId, Long professorId) {
        return jwtService.generateToken(new AuthenticatedUser(userId, "user" + userId + "@campusflow.com", role, studentId, professorId));
    }

    private String adminToken() {
        return token(1L, "ADMIN", null, null);
    }

    private String professorToken() {
        return token(2L, "PROFESSOR", null, 1L);
    }

    private String aliceToken() {
        return token(4L, "STUDENT", 1L, null);
    }

    private RemoteGroupResponse group(long id, String name, long classId, String className) {
        return new RemoteGroupResponse(id, name, classId, className);
    }

    @BeforeEach
    void stubGroups() {
        when(academicClient.getGroup(1L)).thenReturn(group(1L, "L2-INFO-A", 1L, "L2 Informatique"));
        when(academicClient.getGroup(2L)).thenReturn(group(2L, "L2-INFO-B", 1L, "L2 Informatique"));
        when(academicClient.getGroup(3L)).thenReturn(group(3L, "L3-INFO-A", 2L, "L3 Informatique"));
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/students"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/students")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void studentsCannotListSearchOrFilterStudents() throws Exception {
        mockMvc.perform(get("/api/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/students/search").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/students/group/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    void professorAndAdminCanListAndSearchStudents() throws Exception {
        mockMvc.perform(get("/api/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)))
                .andExpect(jsonPath("$[0].studentNumber").value("ETU001"));

        mockMvc.perform(get("/api/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)));

        mockMvc.perform(get("/api/students/search").param("name", "dupont")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].email").value("alice.dupont@campusflow.com"));

        mockMvc.perform(get("/api/students/search").param("groupId", "2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].lastName").value("Bernard"))
                .andExpect(jsonPath("$[1].lastName").value("Haddad"));

        mockMvc.perform(get("/api/students/search").param("name", "benali")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].firstName").value("Yassine"));

        mockMvc.perform(get("/api/students/group/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].lastName").value("Benali"));
    }

    @Test
    @Order(4)
    void searchByClassNameUsesAcademicServiceToResolveGroups() throws Exception {
        when(academicClient.searchGroups("L2")).thenReturn(List.of(
                group(1L, "L2-INFO-A", 1L, "L2 Informatique"),
                group(2L, "L2-INFO-B", 1L, "L2 Informatique")));

        mockMvc.perform(get("/api/students/search").param("className", "L2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)));

        mockMvc.perform(get("/api/students/search").param("className", "L2").param("name", "benali")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].studentNumber").value("ETU002"));

        mockMvc.perform(get("/api/students/search").param("className", "Unknown")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        verify(academicClient, org.mockito.Mockito.times(2)).searchGroups("L2");
        verify(academicClient, org.mockito.Mockito.times(1)).searchGroups("Unknown");
    }

    @Test
    @Order(5)
    void studentCanOnlyConsultOwnProfile() throws Exception {
        mockMvc.perform(get("/api/students/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"))
                .andExpect(jsonPath("$.groupId").value(1));

        mockMvc.perform(get("/api/students/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own information"));
    }

    @Test
    @Order(6)
    void adminConsultingUnknownStudentGets404() throws Exception {
        mockMvc.perform(get("/api/students/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Student not found with id 999"));
    }

    @Test
    @Order(7)
    void adminCreatesStudentWithGroupVerification() throws Exception {
        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\" etu900 \",\"firstName\":\" New \",\"lastName\":\" Student \",\"email\":\"New.Student@CampusFlow.com\",\"phone\":\"+33612345678\",\"dateOfBirth\":\"2004-01-15\",\"groupId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.studentNumber").value("ETU900"))
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.lastName").value("Student"))
                .andExpect(jsonPath("$.email").value("new.student@campusflow.com"))
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.phone").value("+33612345678"))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdStudentId = node.get("id").asLong();
                });
        verify(academicClient).getGroup(1L);

        mockMvc.perform(get("/api/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(7)));

        mockMvc.perform(get("/api/students/" + createdStudentId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentNumber").value("ETU900"));
    }

    @Test
    @Order(8)
    void createValidationErrorsReturn400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"\",\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"bad\",\"dateOfBirth\":\"2999-01-01\",\"groupId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.studentNumber").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.dateOfBirth").exists())
                .andExpect(jsonPath("$.fieldErrors.groupId").exists());
    }

    @Test
    @Order(9)
    void createRejectsDuplicatesAndUnknownGroup() throws Exception {
        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU900\",\"firstName\":\"Dup\",\"lastName\":\"Number\",\"email\":\"dup.number@campusflow.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A student with number 'ETU900' already exists"));

        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU901\",\"firstName\":\"Dup\",\"lastName\":\"Email\",\"email\":\"new.student@campusflow.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A student with email 'new.student@campusflow.com' already exists"));

        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU902\",\"firstName\":\"Ghost\",\"lastName\":\"Group\",\"email\":\"ghost.group@campusflow.com\",\"groupId\":99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Group does not exist with id 99"));
    }

    @Test
    @Order(10)
    void onlyAdminCanCreateOrModifyStudents() throws Exception {
        String payload = "{\"studentNumber\":\"ETU910\",\"firstName\":\"No\",\"lastName\":\"Way\",\"email\":\"no.way@campusflow.com\"}";

        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/students")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/students/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/students/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(11)
    void adminUpdatesStudent() throws Exception {
        mockMvc.perform(put("/api/students/" + createdStudentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU900\",\"firstName\":\"Updated\",\"lastName\":\"Student\",\"email\":\"new.student@campusflow.com\",\"groupId\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Updated"))
                .andExpect(jsonPath("$.studentNumber").value("ETU900"))
                .andExpect(jsonPath("$.groupId").value(2));
        verify(academicClient).getGroup(2L);

        mockMvc.perform(put("/api/students/" + createdStudentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU900\",\"firstName\":\"Updated\",\"lastName\":\"Student\",\"email\":\"new.student@campusflow.com\",\"groupId\":99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Group does not exist with id 99"));

        mockMvc.perform(put("/api/students/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNumber\":\"ETU999\",\"firstName\":\"No\",\"lastName\":\"Body\",\"email\":\"nobody@campusflow.com\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(12)
    void adminAssignsStudentToGroup() throws Exception {
        mockMvc.perform(put("/api/students/" + createdStudentId + "/group")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(3));
        verify(academicClient).getGroup(3L);

        mockMvc.perform(put("/api/students/" + createdStudentId + "/group")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":99}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Group does not exist with id 99"));

        mockMvc.perform(put("/api/students/" + createdStudentId + "/group")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.groupId").exists());

        mockMvc.perform(put("/api/students/999/group")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groupId\":1}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(13)
    void adminDeletesStudent() throws Exception {
        mockMvc.perform(delete("/api/students/" + createdStudentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/students/" + createdStudentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/students/" + createdStudentId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/students").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(6)));
    }
}
