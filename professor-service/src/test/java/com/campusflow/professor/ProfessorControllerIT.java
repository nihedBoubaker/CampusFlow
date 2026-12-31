package com.campusflow.professor;

import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.professor.client.AcademicClient;
import com.campusflow.professor.client.RemoteSubjectResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.times;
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
class ProfessorControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @MockitoBean
    private AcademicClient academicClient;

    private static long createdProfessorId;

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

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/professors"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/professors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void authenticatedUsersCanConsultProfessors() throws Exception {
        mockMvc.perform(get("/api/professors").header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].employeeNumber").value("MART001"))
                .andExpect(jsonPath("$[0].subjectIds", containsInAnyOrder(1, 3)))
                .andExpect(jsonPath("$[1].employeeNumber").value("BEN001"));

        mockMvc.perform(get("/api/professors/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Sophie"))
                .andExpect(jsonPath("$.lastName").value("Martin"))
                .andExpect(jsonPath("$.departmentId").value(1))
                .andExpect(jsonPath("$.email").value("sophie.martin@campusflow.com"));

        mockMvc.perform(get("/api/professors/search").param("name", "benali")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].firstName").value("Karim"));

        mockMvc.perform(get("/api/professors/department/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/professors/subject/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].employeeNumber").value("BEN001"));

        mockMvc.perform(get("/api/professors/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Professor not found with id 999"));
    }

    @Test
    @Order(3)
    void onlyAdminCanCreateUpdateOrDeleteProfessors() throws Exception {
        String payload = "{\"employeeNumber\":\"EMP900\",\"firstName\":\"No\",\"lastName\":\"Way\",\"email\":\"no.way@campusflow.com\",\"departmentId\":1}";

        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/professors/1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(4)
    void createValidationErrorsReturn400() throws Exception {
        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\"\",\"firstName\":\"A\",\"lastName\":\"B\",\"email\":\"bad\",\"departmentId\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.employeeNumber").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.departmentId").exists());
    }

    @Test
    @Order(5)
    void adminCreatesProfessor() throws Exception {
        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\" emp900 \",\"firstName\":\" New \",\"lastName\":\" Professor \",\"email\":\"New.Professor@CampusFlow.com\",\"phone\":\"+33633333333\",\"departmentId\":1}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.employeeNumber").value("EMP900"))
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.lastName").value("Professor"))
                .andExpect(jsonPath("$.email").value("new.professor@campusflow.com"))
                .andExpect(jsonPath("$.phone").value("+33633333333"))
                .andExpect(jsonPath("$.departmentId").value(1))
                .andExpect(jsonPath("$.subjectIds", hasSize(0)))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdProfessorId = node.get("id").asLong();
                });

        mockMvc.perform(get("/api/professors").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    @Order(6)
    void createRejectsDuplicates() throws Exception {
        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\"EMP900\",\"firstName\":\"Dup\",\"lastName\":\"Number\",\"email\":\"dup.number@campusflow.com\",\"departmentId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A professor with number 'EMP900' already exists"));

        mockMvc.perform(post("/api/professors")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\"EMP901\",\"firstName\":\"Dup\",\"lastName\":\"Email\",\"email\":\"new.professor@campusflow.com\",\"departmentId\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A professor with email 'new.professor@campusflow.com' already exists"));
    }

    @Test
    @Order(7)
    void adminUpdatesProfessor() throws Exception {
        mockMvc.perform(put("/api/professors/" + createdProfessorId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\"EMP900\",\"firstName\":\"Updated\",\"lastName\":\"Professor\",\"email\":\"new.professor@campusflow.com\",\"departmentId\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Updated"))
                .andExpect(jsonPath("$.departmentId").value(2));

        mockMvc.perform(put("/api/professors/999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeNumber\":\"EMP999\",\"firstName\":\"No\",\"lastName\":\"Body\",\"email\":\"nobody@campusflow.com\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(8)
    void assignSubjectsVerifiesEachDistinctSubjectThroughAcademicService() throws Exception {
        when(academicClient.getSubject(2L)).thenReturn(new RemoteSubjectResponse(2L, "DBA", "Bases de donnees avancees"));
        when(academicClient.getSubject(3L)).thenReturn(new RemoteSubjectResponse(3L, "RES", "Reseaux et Securite"));

        mockMvc.perform(put("/api/professors/" + createdProfessorId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[2,2,3]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subjectIds", hasSize(2)))
                .andExpect(jsonPath("$.subjectIds", containsInAnyOrder(2, 3)));

        verify(academicClient, times(1)).getSubject(2L);
        verify(academicClient, times(1)).getSubject(3L);
    }

    @Test
    @Order(9)
    void assignSubjectsRejectsUnknownSubjectAndInvalidRequests() throws Exception {
        when(academicClient.getSubject(99L)).thenThrow(new RemoteResourceNotFoundException("Subject not found with id 99"));

        mockMvc.perform(put("/api/professors/" + createdProfessorId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[2,99]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Subject not found with id 99"));

        mockMvc.perform(put("/api/professors/" + createdProfessorId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.subjectIds").exists());

        mockMvc.perform(put("/api/professors/" + createdProfessorId + "/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[-1]}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/professors/999/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[2]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Professor not found with id 999"));

        mockMvc.perform(put("/api/professors/1/subjects")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + professorToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectIds\":[1]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(10)
    void adminDeletesProfessor() throws Exception {
        mockMvc.perform(delete("/api/professors/" + createdProfessorId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/professors/" + createdProfessorId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/professors/" + createdProfessorId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/professors").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }
}
