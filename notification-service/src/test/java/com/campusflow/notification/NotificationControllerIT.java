package com.campusflow.notification;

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

import java.time.Duration;
import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class NotificationControllerIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;

    private static long createdStudentNotificationId;
    private static long createdAdminNotificationId;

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

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/my")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/notifications/1/read")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/notifications/read-all")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"ADMIN\",\"type\":\"INFO\",\"title\":\"T\",\"message\":\"M\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void studentCannotCreateNotification() throws Exception {
        mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student1Token()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"STUDENT\",\"studentId\":1,\"type\":\"INFO\",\"title\":\"T\",\"message\":\"M\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @Order(3)
    void listingResolvesScopeAccordingToRole() throws Exception {
        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(2))
                .andExpect(jsonPath("$[0].recipientRole").value("ADMIN"))
                .andExpect(jsonPath("$[0].type").value("ABSENCE_THRESHOLD_EXCEEDED"))
                .andExpect(jsonPath("$[0].title").value("Seuil d'absence dépassé"))
                .andExpect(jsonPath("$[0].message", containsString("Lea Bernard (id 5)")))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[0].studentId").doesNotExist())
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andExpect(jsonPath("$[0].readAt").doesNotExist())
                .andExpect(jsonPath("$[1].id").value(1))
                .andExpect(jsonPath("$[1].message", containsString("Yassine Benali (id 2)")));

        mockMvc.perform(get("/api/notifications").param("studentId", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(5))
                .andExpect(jsonPath("$[0].recipientRole").value("STUDENT"))
                .andExpect(jsonPath("$[0].studentId").value(2))
                .andExpect(jsonPath("$[0].type").value("ABSENCE_RECORDED"))
                .andExpect(jsonPath("$[0].title").value("Absence enregistrée"))
                .andExpect(jsonPath("$[0].message", containsString("Seance 1 - Reseaux et Securite")))
                .andExpect(jsonPath("$[1].id").value(4))
                .andExpect(jsonPath("$[1].message", containsString("Seance 1 - Spring Boot Fundamentals")));

        mockMvc.perform(get("/api/notifications").param("studentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].type").value("JUSTIFICATION_APPROVED"))
                .andExpect(jsonPath("$[0].title").value("Justificatif approuvé"))
                .andExpect(jsonPath("$[0].message", containsString("justificatif n°1")));

        mockMvc.perform(get("/api/notifications/my").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(3))
                .andExpect(jsonPath("$[0].recipientRole").value("STUDENT"))
                .andExpect(jsonPath("$[0].studentId").value(1))
                .andExpect(jsonPath("$[0].read").value(false));

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(5))
                .andExpect(jsonPath("$[1].id").value(4));

        mockMvc.perform(get("/api/notifications").param("studentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].studentId").value(2));

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(6))
                .andExpect(jsonPath("$[0].studentId").value(5))
                .andExpect(jsonPath("$[0].message", containsString("Lea Bernard")));

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    @Order(4)
    void unreadCountsAreScopedByRole() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "5")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    @Order(5)
    void singleNotificationAccessIsRestrictedToTheAddressee() throws Exception {
        mockMvc.perform(get("/api/notifications/1").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.recipientRole").value("ADMIN"));
        mockMvc.perform(get("/api/notifications/3").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This notification is not addressed to administrators"));

        mockMvc.perform(get("/api/notifications/3").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.studentId").value(1));
        mockMvc.perform(get("/api/notifications/4").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own notifications"));
        mockMvc.perform(get("/api/notifications/1").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own notifications"));
        mockMvc.perform(get("/api/notifications/5").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.studentId").value(2));

        mockMvc.perform(get("/api/notifications/1").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only consult your own notifications"));
        mockMvc.perform(get("/api/notifications/3").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You can only consult your own notifications"));

        mockMvc.perform(get("/api/notifications/999").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Notification not found with id 999"));

        mockMvc.perform(put("/api/notifications/4/read").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("A student can only consult their own notifications"));
        mockMvc.perform(put("/api/notifications/3/read").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("This notification is not addressed to administrators"));
        mockMvc.perform(put("/api/notifications/999/read").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isNotFound());
    }

    @Test
    @Order(6)
    void createValidatesAndPersistsNotifications() throws Exception {
        mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed for one or more fields"))
                .andExpect(jsonPath("$.fieldErrors.recipientRole").exists())
                .andExpect(jsonPath("$.fieldErrors.type").exists())
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.message").exists());

        mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"PARENT\",\"type\":\"INFO\",\"title\":\"Titre\",\"message\":\"Message\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid recipientRole 'PARENT'. Allowed values: STUDENT, ADMIN"));

        mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"ADMIN\",\"type\":\"UNKNOWN\",\"title\":\"Titre\",\"message\":\"Message\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid notification type 'UNKNOWN'. Allowed values: ABSENCE_RECORDED, "
                        + "ABSENCE_THRESHOLD_EXCEEDED, JUSTIFICATION_APPROVED, JUSTIFICATION_REJECTED, INFO"));

        mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"STUDENT\",\"type\":\"INFO\",\"title\":\"Titre\",\"message\":\"Message\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("studentId is required for STUDENT notifications"));

        MvcResult studentResult = mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\" student \",\"studentId\":2,\"type\":\" absence_recorded \","
                                + "\"title\":\"  Titre test  \",\"message\":\"  Message test  \"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.recipientRole").value("STUDENT"))
                .andExpect(jsonPath("$.studentId").value(2))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.type").value("ABSENCE_RECORDED"))
                .andExpect(jsonPath("$.title").value("Titre test"))
                .andExpect(jsonPath("$.message").value("Message test"))
                .andExpect(jsonPath("$.read").value(false))
                .andExpect(jsonPath("$.readAt").doesNotExist())
                .andExpect(jsonPath("$.createdAt").exists())
                .andReturn();
        createdStudentNotificationId = readJson(studentResult).get("id").asLong();

        MvcResult adminResult = mockMvc.perform(post("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, bearer(professorToken()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientRole\":\"admin\",\"type\":\"INFO\",\"title\":\"Info prof\",\"message\":\"Message prof\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.recipientRole").value("ADMIN"))
                .andExpect(jsonPath("$.studentId").doesNotExist())
                .andExpect(jsonPath("$.type").value("INFO"))
                .andExpect(jsonPath("$.title").value("Info prof"))
                .andExpect(jsonPath("$.message").value("Message prof"))
                .andExpect(jsonPath("$.read").value(false))
                .andReturn();
        createdAdminNotificationId = readJson(adminResult).get("id").asLong();

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(createdStudentNotificationId))
                .andExpect(jsonPath("$[0].title").value("Titre test"))
                .andExpect(jsonPath("$[1].id").value(5))
                .andExpect(jsonPath("$[2].id").value(4));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(createdAdminNotificationId))
                .andExpect(jsonPath("$[0].title").value("Info prof"))
                .andExpect(jsonPath("$[1].id").value(2))
                .andExpect(jsonPath("$[2].id").value(1));
    }

    @Test
    @Order(7)
    void markAsReadSetsReadAtAndIsIdempotent() throws Exception {
        MvcResult first = mockMvc.perform(put("/api/notifications/3/read")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3))
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists())
                .andReturn();
        String readAt = readJson(first).get("readAt").asText();

        MvcResult second = mockMvc.perform(put("/api/notifications/3/read")
                        .header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists())
                .andReturn();
        String storedReadAt = readJson(second).get("readAt").asText();
        long driftNanos = Math.abs(Duration.between(Instant.parse(readAt), Instant.parse(storedReadAt)).toNanos());
        assertTrue(driftNanos < 1_000, "Stored readAt must match the returned instant within database microsecond rounding");

        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        MvcResult my = mockMvc.perform(get("/api/notifications/my").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].read").value(true))
                .andExpect(jsonPath("$[0].readAt").exists())
                .andReturn();
        assertEquals(Instant.parse(storedReadAt), Instant.parse(readJson(my).get(0).get("readAt").asText()));

        mockMvc.perform(put("/api/notifications/2/read").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(2))
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists());
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(2));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));
    }

    @Test
    @Order(8)
    void markAllAsReadOnlyAffectsCurrentScope() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(put("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        MvcResult adminList = mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andReturn();
        for (JsonNode node : readJson(adminList)) {
            assertTrue(node.get("read").asBoolean(), "Admin notification should be read: " + node);
            assertTrue(node.hasNonNull("readAt"), "Admin notification should have readAt: " + node);
        }

        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(3));
        mockMvc.perform(put("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        mockMvc.perform(get("/api/notifications/unread-count").param("studentId", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        MvcResult student2List = mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andReturn();
        for (JsonNode node : readJson(student2List)) {
            assertTrue(node.get("read").asBoolean(), "Student 2 notification should be read: " + node);
        }

        mockMvc.perform(put("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(professorToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        mockMvc.perform(put("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
        mockMvc.perform(get("/api/notifications/my").header(HttpHeaders.AUTHORIZATION, bearer(student5Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(6))
                .andExpect(jsonPath("$[0].read").value(true))
                .andExpect(jsonPath("$[0].readAt").exists());
    }

    @Test
    @Order(9)
    void readStateIsPersistedAcrossEndpoints() throws Exception {
        mockMvc.perform(get("/api/notifications/3").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").exists());
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student1Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        mockMvc.perform(get("/api/notifications/1").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications/" + createdAdminNotificationId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Info prof"))
                .andExpect(jsonPath("$.read").value(true));

        mockMvc.perform(get("/api/notifications/" + createdStudentNotificationId).header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Titre test"))
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(student2Token())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        MvcResult all = mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andReturn();
        assertEquals(3, readJson(all).size());
    }
}
