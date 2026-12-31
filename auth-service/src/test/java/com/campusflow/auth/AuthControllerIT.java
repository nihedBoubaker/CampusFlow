package com.campusflow.auth;

import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;

    private static long createdProfessorUserId;

    private String token(long userId, String email, String role, Long studentId, Long professorId) {
        return jwtService.generateToken(new AuthenticatedUser(userId, email, role, studentId, professorId));
    }

    private String adminToken() {
        return token(1L, "admin@campusflow.com", "ADMIN", null, null);
    }

    private String aliceToken() {
        return token(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null);
    }

    private JsonNode login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    @Order(1)
    void loginAdminReturnsSignedToken() throws Exception {
        JsonNode body = login("admin@campusflow.com", "Admin@123");

        assertTrue(body.get("token").asText().length() > 20);
        assertEquals("Bearer", body.get("tokenType").asText());
        assertEquals(86_400_000L, body.get("expiresIn").asLong());
        assertEquals(1L, body.get("userId").asLong());
        assertEquals("admin@campusflow.com", body.get("email").asText());
        assertEquals("ADMIN", body.get("role").asText());
        assertEquals("Admin", body.get("firstName").asText());
        assertEquals("CampusFlow", body.get("lastName").asText());
        assertTrue(jwtService.validateToken(body.get("token").asText()));
        AuthenticatedUser parsed = jwtService.parseToken(body.get("token").asText());
        assertEquals(1L, parsed.userId());
        assertEquals("ADMIN", parsed.role());
    }

    @Test
    @Order(2)
    void loginIsCaseInsensitiveAndReturnsRoleLinkage() throws Exception {
        JsonNode professor = login("SOPHIE.MARTIN@campusflow.com", "Prof@123");
        assertEquals("PROFESSOR", professor.get("role").asText());
        assertEquals(2L, professor.get("userId").asLong());
        assertEquals(1L, professor.get("professorId").asLong());
        assertTrue(!professor.has("studentId"));

        JsonNode student = login("alice.dupont@campusflow.com", "Student@123");
        assertEquals("STUDENT", student.get("role").asText());
        assertEquals(1L, student.get("studentId").asLong());
        assertTrue(!student.has("professorId"));
    }

    @Test
    @Order(3)
    void loginWrongPasswordReturns401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@campusflow.com\",\"password\":\"WrongPass@1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @Order(4)
    void loginUnknownEmailReturns401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ghost@campusflow.com\",\"password\":\"Student@123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    @Order(5)
    void loginValidationErrorsReturn400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.email").exists());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@campusflow.com\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    @Order(6)
    void malformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed or unreadable JSON request body"));
    }

    @Test
    @Order(7)
    void validateEndpointReportsValidityWithoutAuthentication() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice.dupont@campusflow.com\",\"password\":\"Student@123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String aliceJwt = objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();

        mockMvc.perform(get("/api/auth/validate").param("token", aliceJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.userId").value(4))
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.studentId").value(1));

        mockMvc.perform(get("/api/auth/validate").param("token", "not-a-jwt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false));

        mockMvc.perform(get("/api/auth/validate"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Order(8)
    void protectedEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication required: missing, invalid or expired JWT token"));

        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/auth/users/2"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(9)
    void meReturnsAuthenticatedProfileWithoutPassword() throws Exception {
        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(4))
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.lastName").value("Dupont"))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    @Order(10)
    void registerRejectsInvalidRequests() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new.admin@campusflow.com\",\"password\":\"Admin@1234\",\"firstName\":\"New\",\"lastName\":\"Admin\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Public registration cannot create ADMIN accounts"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new.student@campusflow.com\",\"password\":\"Student@123\",\"firstName\":\"New\",\"lastName\":\"Student\",\"role\":\"STUDENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("studentId is required for STUDENT accounts"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new.prof@campusflow.com\",\"password\":\"Prof@1234\",\"firstName\":\"New\",\"lastName\":\"Prof\",\"role\":\"PROFESSOR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("professorId is required for PROFESSOR accounts"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"short.pass@campusflow.com\",\"password\":\"short\",\"firstName\":\"Short\",\"lastName\":\"Pass\",\"role\":\"STUDENT\",\"studentId\":70}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password").exists());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"new.student@campusflow.com\",\"password\":\"Student@123\",\"firstName\":\"New\",\"lastName\":\"Student\",\"role\":\"SUPERADMIN\",\"studentId\":70}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Order(11)
    void registerCreatesStudentAccountAndAllowsLogin() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"New.Student@CampusFlow.com\",\"password\":\"NewStudent@123\",\"firstName\":\" New \",\"lastName\":\" Student \",\"role\":\"STUDENT\",\"studentId\":50}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("new.student@campusflow.com"))
                .andExpect(jsonPath("$.firstName").value("New"))
                .andExpect(jsonPath("$.lastName").value("Student"))
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.studentId").value(50))
                .andExpect(jsonPath("$.enabled").value(true));

        JsonNode loggedIn = login("new.student@campusflow.com", "NewStudent@123");
        assertEquals("STUDENT", loggedIn.get("role").asText());
        assertEquals(50L, loggedIn.get("studentId").asLong());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"default.role@campusflow.com\",\"password\":\"Student@123\",\"firstName\":\"Default\",\"lastName\":\"Role\",\"studentId\":51}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STUDENT"))
                .andExpect(jsonPath("$.studentId").value(51));
    }

    @Test
    @Order(12)
    void registerDuplicateEmailReturns409() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"NEW.STUDENT@campusflow.com\",\"password\":\"NewStudent@123\",\"firstName\":\"Dup\",\"lastName\":\"Licat\",\"role\":\"STUDENT\",\"studentId\":52}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("A user with email 'new.student@campusflow.com' already exists"));
    }

    @Test
    @Order(13)
    void userEndpointsEnforceAdminRole() throws Exception {
        mockMvc.perform(get("/api/auth/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied: insufficient permissions for this resource"));

        mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"forbidden.create@campusflow.com\",\"password\":\"Student@123\",\"firstName\":\"No\",\"lastName\":\"Way\",\"role\":\"STUDENT\",\"studentId\":80}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/auth/users/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(14)
    void adminListsUsersAndConsultsAccount() throws Exception {
        mockMvc.perform(get("/api/auth/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(11)))
                .andExpect(jsonPath("$[0].email").value("admin@campusflow.com"))
                .andExpect(jsonPath("$[0].password").doesNotExist());

        mockMvc.perform(get("/api/auth/users/4").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"))
                .andExpect(jsonPath("$.studentId").value(1));

        mockMvc.perform(get("/api/auth/users/999").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("User not found with id 999"));
    }

    @Test
    @Order(15)
    void nonAdminCanOnlyConsultAndUpdateOwnAccount() throws Exception {
        mockMvc.perform(get("/api/auth/users/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only consult your own account"));

        mockMvc.perform(get("/api/auth/users/4").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"));

        mockMvc.perform(put("/api/auth/users/5")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Hack\",\"lastName\":\"Attempt\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only modify your own account"));

        mockMvc.perform(put("/api/auth/users/4")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alice\",\"lastName\":\"Dupont\",\"enabled\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Only an administrator can change the enabled status of an account"));

        mockMvc.perform(put("/api/auth/users/4")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\" Alicia \",\"lastName\":\" Dupont \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alicia"))
                .andExpect(jsonPath("$.enabled").value(true));

        mockMvc.perform(put("/api/auth/users/4")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Alice\",\"lastName\":\"Dupont\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Alice"));
    }

    @Test
    @Order(16)
    void adminCreatesProfessorAccountWithValidLinkage() throws Exception {
        mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"created.prof@campusflow.com\",\"password\":\"Prof@1234\",\"firstName\":\"Created\",\"lastName\":\"Professor\",\"role\":\"PROFESSOR\",\"professorId\":99}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("PROFESSOR"))
                .andExpect(jsonPath("$.professorId").value(99))
                .andExpect(jsonPath("$.enabled").value(true))
                .andDo(result -> {
                    JsonNode node = objectMapper.readTree(result.getResponse().getContentAsString());
                    createdProfessorUserId = node.get("id").asLong();
                });

        mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"linked.admin@campusflow.com\",\"password\":\"Admin@1234\",\"firstName\":\"Bad\",\"lastName\":\"Admin\",\"role\":\"ADMIN\",\"studentId\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("ADMIN accounts must not be linked to a student or professor"));

        mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice.dupont@campusflow.com\",\"password\":\"Admin@1234\",\"firstName\":\"Dup\",\"lastName\":\"Admin\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/auth/users")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"no.role@campusflow.com\",\"password\":\"Admin@1234\",\"firstName\":\"No\",\"lastName\":\"Role\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.role").exists());
    }

    @Test
    @Order(17)
    void disabledAccountCannotLoginUntilReEnabled() throws Exception {
        mockMvc.perform(put("/api/auth/users/" + createdProfessorUserId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Created\",\"lastName\":\"Professor\",\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"created.prof@campusflow.com\",\"password\":\"Prof@1234\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This account is disabled"));

        mockMvc.perform(put("/api/auth/users/" + createdProfessorUserId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Created\",\"lastName\":\"Professor\",\"enabled\":true,\"password\":\"NewProf@1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"created.prof@campusflow.com\",\"password\":\"Prof@1234\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"created.prof@campusflow.com\",\"password\":\"NewProf@1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("PROFESSOR"));
    }

    @Test
    @Order(18)
    void adminDeletesAccountButNotOwnAccount() throws Exception {
        mockMvc.perform(delete("/api/auth/users/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("You cannot delete your own account"));

        mockMvc.perform(delete("/api/auth/users/" + createdProfessorUserId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/users/" + createdProfessorUserId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/auth/users/" + createdProfessorUserId).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(19)
    void userListExcludesDeletedAccount() throws Exception {
        mockMvc.perform(get("/api/auth/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(11)))
                .andExpect(jsonPath("$[?(@.email == 'created.prof@campusflow.com')]", hasSize(0)));
    }
}
