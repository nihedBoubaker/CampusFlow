package com.campusflow.report;

import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.campusflow.report.client.AcademicClient;
import com.campusflow.report.client.AttendanceClient;
import com.campusflow.report.client.RemoteAttendanceResponse;
import com.campusflow.report.client.RemoteGroupResponse;
import com.campusflow.report.client.RemoteGroupStats;
import com.campusflow.report.client.RemoteStatsSummary;
import com.campusflow.report.client.RemoteStudentResponse;
import com.campusflow.report.client.RemoteStudentStats;
import com.campusflow.report.client.RemoteSubjectResponse;
import com.campusflow.report.client.RemoteSubjectStats;
import com.campusflow.report.client.StatsQuery;
import com.campusflow.report.client.StudentClient;
import com.campusflow.report.entity.ReportRecord;
import com.campusflow.report.repository.ReportRecordRepository;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ReportControllerIT {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private ReportRecordRepository reportRecordRepository;
    @MockitoBean
    private AttendanceClient attendanceClient;
    @MockitoBean
    private AcademicClient academicClient;
    @MockitoBean
    private StudentClient studentClient;

    private static long firstReportId;
    private static long secondReportId;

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

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private RemoteStatsSummary summary() {
        return new RemoteStatsSummary(11, 5, 1, 4, 1, 54.55, 36.36, 9.09, 25.0);
    }

    private RemoteStudentStats studentStats(long studentId, int total, int present, int late, int absent, int excused,
                                            double presenceRate, double absenceRate, double justifiedRate, boolean atRisk) {
        return new RemoteStudentStats(studentId, total, present, late, absent, excused, presenceRate, absenceRate, justifiedRate, 25.0, atRisk);
    }

    private RemoteGroupStats groupStats(long groupId, int total, int present, int late, int absent, int excused,
                                        double presenceRate, double absenceRate, double justifiedRate) {
        return new RemoteGroupStats(groupId, total, present, late, absent, excused, presenceRate, absenceRate, justifiedRate);
    }

    private RemoteSubjectStats subjectStats(long subjectId, int total, int present, int late, int absent, int excused,
                                            double presenceRate, double absenceRate, double justifiedRate) {
        return new RemoteSubjectStats(subjectId, total, present, late, absent, excused, presenceRate, absenceRate, justifiedRate);
    }

    private RemoteStudentResponse student(long id, String number, String first, String last, String email, Long groupId) {
        return new RemoteStudentResponse(id, number, first, last, email, "+33601020304", groupId);
    }

    private RemoteAttendanceResponse attendance(long id, long studentId, long sessionId, long subjectId, long groupId,
                                                LocalDate date, String status, String note, long recordedBy, Long justificationId) {
        return new RemoteAttendanceResponse(id, studentId, sessionId, subjectId, groupId, date, status, note, recordedBy, justificationId);
    }

    @BeforeEach
    void stubRemoteServices() {
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getAtRiskStudents(any(StatsQuery.class))).thenReturn(List.of(
                studentStats(2, 2, 0, 0, 2, 0, 0.0, 100.0, 0.0, true),
                studentStats(5, 1, 0, 0, 1, 0, 0.0, 100.0, 0.0, true)));
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of(
                groupStats(1, 9, 5, 1, 3, 0, 66.67, 33.33, 0.0),
                groupStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0)));
        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of(
                subjectStats(3, 3, 1, 1, 1, 0, 33.33, 33.33, 0.0),
                subjectStats(1, 6, 4, 1, 1, 0, 66.67, 16.67, 0.0),
                subjectStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0)));
        when(attendanceClient.getStatsByStudent(any(StatsQuery.class))).thenReturn(List.of(
                studentStats(1, 3, 2, 0, 0, 1, 66.67, 0.0, 33.33, false),
                studentStats(2, 2, 0, 0, 2, 0, 0.0, 100.0, 0.0, true),
                studentStats(3, 2, 1, 1, 0, 0, 100.0, 0.0, 0.0, false)));
        when(attendanceClient.getStudentStats(eq(1L), any(StatsQuery.class)))
                .thenReturn(studentStats(1, 3, 2, 0, 0, 1, 66.67, 0.0, 33.33, false));
        when(attendanceClient.getStudentAttendances(1L)).thenReturn(List.of(
                attendance(9, 1, 4, 3, 1, LocalDate.of(2026, 12, 18), "EXCUSED", "Absence justifiee (justificatif 1)", 1, 1L),
                attendance(4, 1, 2, 1, 1, LocalDate.of(2026, 12, 16), "PRESENT", null, 1, null),
                attendance(1, 1, 1, 1, 1, LocalDate.of(2026, 12, 14), "PRESENT", null, 1, null)));

        when(studentClient.getStudent(1L)).thenReturn(student(1, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L));
        when(studentClient.getStudent(2L)).thenReturn(student(2, "ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", 1L));
        when(studentClient.getStudent(3L)).thenReturn(student(3, "ETU003", "Chloe", "Martin", "chloe.martin@campusflow.com", 1L));
        when(studentClient.getStudent(5L)).thenReturn(student(5, "ETU005", "Lea", "Bernard", "lea.bernard@campusflow.com", 2L));
        when(studentClient.getStudent(999L)).thenThrow(new RemoteResourceNotFoundException("Student not found with id 999"));
        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                student(1, "ETU001", "Alice", "Dupont", "alice.dupont@campusflow.com", 1L),
                student(2, "ETU002", "Yassine", "Benali", "yassine.benali@campusflow.com", 1L),
                student(3, "ETU003", "Chloe", "Martin", "chloe.martin@campusflow.com", 1L)));
        when(studentClient.getStudentsByGroup(2L)).thenReturn(List.of(
                student(4, "ETU004", "Omar", "Haddad", "omar.haddad@campusflow.com", 2L),
                student(5, "ETU005", "Lea", "Bernard", "lea.bernard@campusflow.com", 2L)));
        when(studentClient.getStudentsByGroup(3L)).thenReturn(List.of(
                student(6, "ETU006", "Thomas", "Petit", "thomas.petit@campusflow.com", 3L)));

        when(academicClient.getGroup(1L)).thenReturn(new RemoteGroupResponse(1L, "L2-INFO-A", 30, 1L, "L2 Informatique", "L2", 1L));
        when(academicClient.getGroup(2L)).thenReturn(new RemoteGroupResponse(2L, "L2-INFO-B", 30, 1L, "L2 Informatique", "L2", 1L));
        when(academicClient.getGroup(3L)).thenReturn(new RemoteGroupResponse(3L, "L3-INFO-A", 25, 2L, "L3 Informatique", "L3", 1L));
        when(academicClient.getGroup(999L)).thenThrow(new RemoteResourceNotFoundException("Group not found with id 999"));
        when(academicClient.getSubject(1L)).thenReturn(new RemoteSubjectResponse(1L, "SPRING", "Java EE & Spring Boot", "Spring Boot", 6, 1L));
        when(academicClient.getSubject(2L)).thenReturn(new RemoteSubjectResponse(2L, "DBA", "Bases de donnees avancees", "SQL", 5, 1L));
        when(academicClient.getSubject(3L)).thenReturn(new RemoteSubjectResponse(3L, "RES", "Reseaux et Securite", "Reseaux", 4, 1L));
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    @Order(1)
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/reports/summary")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/students/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/groups/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/subjects")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/subjects/top-absences")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/period").param("from", "2026-12-01").param("to", "2026-12-31"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/history")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/reports/history/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @Order(2)
    void nonAdminRolesAreForbiddenOnEveryReportEndpoint() throws Exception {
        for (String token : List.of(professorToken(), studentToken())) {
            mockMvc.perform(get("/api/reports/summary").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/students/1").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/groups/1").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/subjects").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/subjects/top-absences").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/period").param("from", "2026-12-01").param("to", "2026-12-31")
                            .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/history").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/reports/history/1").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(attendanceClient, academicClient, studentClient);
    }

    @Test
    @Order(3)
    void summaryAggregatesRemoteStatistics() throws Exception {
        mockMvc.perform(get("/api/reports/summary").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").exists())
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").doesNotExist())
                .andExpect(jsonPath("$.summary.total").value(11))
                .andExpect(jsonPath("$.summary.present").value(5))
                .andExpect(jsonPath("$.summary.late").value(1))
                .andExpect(jsonPath("$.summary.absent").value(4))
                .andExpect(jsonPath("$.summary.excused").value(1))
                .andExpect(jsonPath("$.summary.presenceRate").value(54.55))
                .andExpect(jsonPath("$.summary.absenceRate").value(36.36))
                .andExpect(jsonPath("$.summary.justifiedAbsenceRate").value(9.09))
                .andExpect(jsonPath("$.summary.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.atRiskCount").value(2))
                .andExpect(jsonPath("$.atRiskStudents", hasSize(2)))
                .andExpect(jsonPath("$.atRiskStudents[0].studentId").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].studentNumber").value("ETU002"))
                .andExpect(jsonPath("$.atRiskStudents[0].firstName").value("Yassine"))
                .andExpect(jsonPath("$.atRiskStudents[0].lastName").value("Benali"))
                .andExpect(jsonPath("$.atRiskStudents[0].totalSessions").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].absent").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].absenceRate").value(100.0))
                .andExpect(jsonPath("$.atRiskStudents[0].thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.atRiskStudents[1].studentId").value(5))
                .andExpect(jsonPath("$.atRiskStudents[1].firstName").value("Lea"))
                .andExpect(jsonPath("$.atRiskStudents[1].lastName").value("Bernard"))
                .andExpect(jsonPath("$.groups", hasSize(2)))
                .andExpect(jsonPath("$.groups[0].groupId").value(1))
                .andExpect(jsonPath("$.groups[0].groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.groups[0].className").value("L2 Informatique"))
                .andExpect(jsonPath("$.groups[0].studentCount").value(3))
                .andExpect(jsonPath("$.groups[0].total").value(9))
                .andExpect(jsonPath("$.groups[0].present").value(5))
                .andExpect(jsonPath("$.groups[0].late").value(1))
                .andExpect(jsonPath("$.groups[0].absent").value(3))
                .andExpect(jsonPath("$.groups[0].excused").value(0))
                .andExpect(jsonPath("$.groups[0].presenceRate").value(66.67))
                .andExpect(jsonPath("$.groups[0].absenceRate").value(33.33))
                .andExpect(jsonPath("$.groups[0].justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$.groups[1].groupId").value(2))
                .andExpect(jsonPath("$.groups[1].groupName").value("L2-INFO-B"))
                .andExpect(jsonPath("$.groups[1].studentCount").value(2))
                .andExpect(jsonPath("$.groups[1].absenceRate").value(50.0))
                .andExpect(jsonPath("$.subjects", hasSize(3)))
                .andExpect(jsonPath("$.subjects[0].subjectId").value(1))
                .andExpect(jsonPath("$.subjects[0].subjectCode").value("SPRING"))
                .andExpect(jsonPath("$.subjects[0].subjectName").value("Java EE & Spring Boot"))
                .andExpect(jsonPath("$.subjects[0].total").value(6))
                .andExpect(jsonPath("$.subjects[0].present").value(4))
                .andExpect(jsonPath("$.subjects[0].late").value(1))
                .andExpect(jsonPath("$.subjects[0].absent").value(1))
                .andExpect(jsonPath("$.subjects[0].excused").value(0))
                .andExpect(jsonPath("$.subjects[0].presenceRate").value(66.67))
                .andExpect(jsonPath("$.subjects[0].absenceRate").value(16.67))
                .andExpect(jsonPath("$.subjects[0].justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$.subjects[1].subjectId").value(2))
                .andExpect(jsonPath("$.subjects[1].subjectCode").value("DBA"))
                .andExpect(jsonPath("$.subjects[2].subjectId").value(3))
                .andExpect(jsonPath("$.subjects[2].subjectCode").value("RES"));

        mockMvc.perform(get("/api/reports/summary").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-14"))
                .andExpect(jsonPath("$.to").value("2026-12-18"));
        verify(attendanceClient).getSummary(argThat(query -> query != null
                && LocalDate.of(2026, 12, 14).equals(query.getFrom())
                && LocalDate.of(2026, 12, 18).equals(query.getTo())));

        mockMvc.perform(get("/api/reports/summary").param("from", "2026-12-18").param("to", "2026-12-14")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        mockMvc.perform(get("/api/reports/summary").param("from", "not-a-date")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'from'"));
    }

    @Test
    @Order(4)
    void studentReportCombinesIdentityStatisticsAndAttendanceHistory() throws Exception {
        mockMvc.perform(get("/api/reports/students/1").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").exists())
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").doesNotExist())
                .andExpect(jsonPath("$.studentId").value(1))
                .andExpect(jsonPath("$.studentNumber").value("ETU001"))
                .andExpect(jsonPath("$.firstName").value("Alice"))
                .andExpect(jsonPath("$.lastName").value("Dupont"))
                .andExpect(jsonPath("$.email").value("alice.dupont@campusflow.com"))
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.stats.studentId").value(1))
                .andExpect(jsonPath("$.stats.totalSessions").value(3))
                .andExpect(jsonPath("$.stats.present").value(2))
                .andExpect(jsonPath("$.stats.late").value(0))
                .andExpect(jsonPath("$.stats.absent").value(0))
                .andExpect(jsonPath("$.stats.excused").value(1))
                .andExpect(jsonPath("$.stats.presenceRate").value(66.67))
                .andExpect(jsonPath("$.stats.absenceRate").value(0.0))
                .andExpect(jsonPath("$.stats.justifiedAbsenceRate").value(33.33))
                .andExpect(jsonPath("$.stats.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.stats.atRisk").value(false))
                .andExpect(jsonPath("$.attendances", hasSize(3)))
                .andExpect(jsonPath("$.attendances[0].id").value(9))
                .andExpect(jsonPath("$.attendances[0].studentId").value(1))
                .andExpect(jsonPath("$.attendances[0].sessionId").value(4))
                .andExpect(jsonPath("$.attendances[0].subjectId").value(3))
                .andExpect(jsonPath("$.attendances[0].groupId").value(1))
                .andExpect(jsonPath("$.attendances[0].sessionDate").value("2026-12-18"))
                .andExpect(jsonPath("$.attendances[0].status").value("EXCUSED"))
                .andExpect(jsonPath("$.attendances[0].note").value("Absence justifiee (justificatif 1)"))
                .andExpect(jsonPath("$.attendances[0].recordedBy").value(1))
                .andExpect(jsonPath("$.attendances[0].justificationId").value(1))
                .andExpect(jsonPath("$.attendances[1].id").value(4))
                .andExpect(jsonPath("$.attendances[1].status").value("PRESENT"))
                .andExpect(jsonPath("$.attendances[1].justificationId").doesNotExist())
                .andExpect(jsonPath("$.attendances[2].id").value(1));

        mockMvc.perform(get("/api/reports/students/1").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-14"))
                .andExpect(jsonPath("$.to").value("2026-12-18"));
        verify(attendanceClient).getStudentStats(eq(1L), argThat(query -> query != null
                && LocalDate.of(2026, 12, 14).equals(query.getFrom())
                && LocalDate.of(2026, 12, 18).equals(query.getTo())));

        mockMvc.perform(get("/api/reports/students/1").param("from", "2027-01-02").param("to", "2027-01-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        mockMvc.perform(get("/api/reports/students/999").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Student not found with id 999"));
    }

    @Test
    @Order(5)
    void groupReportIncludesGroupStatisticsAndPerStudentLines() throws Exception {
        mockMvc.perform(get("/api/reports/groups/1").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedAt").exists())
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").doesNotExist())
                .andExpect(jsonPath("$.groupId").value(1))
                .andExpect(jsonPath("$.groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.className").value("L2 Informatique"))
                .andExpect(jsonPath("$.stats.groupId").value(1))
                .andExpect(jsonPath("$.stats.total").value(9))
                .andExpect(jsonPath("$.stats.present").value(5))
                .andExpect(jsonPath("$.stats.late").value(1))
                .andExpect(jsonPath("$.stats.absent").value(3))
                .andExpect(jsonPath("$.stats.excused").value(0))
                .andExpect(jsonPath("$.stats.presenceRate").value(66.67))
                .andExpect(jsonPath("$.stats.absenceRate").value(33.33))
                .andExpect(jsonPath("$.stats.justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$.studentCount").value(3))
                .andExpect(jsonPath("$.students", hasSize(3)))
                .andExpect(jsonPath("$.students[0].studentId").value(1))
                .andExpect(jsonPath("$.students[0].studentNumber").value("ETU001"))
                .andExpect(jsonPath("$.students[0].firstName").value("Alice"))
                .andExpect(jsonPath("$.students[0].lastName").value("Dupont"))
                .andExpect(jsonPath("$.students[0].stats.totalSessions").value(3))
                .andExpect(jsonPath("$.students[0].stats.absenceRate").value(0.0))
                .andExpect(jsonPath("$.students[0].stats.atRisk").value(false))
                .andExpect(jsonPath("$.students[1].studentId").value(2))
                .andExpect(jsonPath("$.students[1].firstName").value("Yassine"))
                .andExpect(jsonPath("$.students[1].stats.absent").value(2))
                .andExpect(jsonPath("$.students[1].stats.absenceRate").value(100.0))
                .andExpect(jsonPath("$.students[1].stats.atRisk").value(true))
                .andExpect(jsonPath("$.students[2].studentId").value(3))
                .andExpect(jsonPath("$.students[2].firstName").value("Chloe"))
                .andExpect(jsonPath("$.students[2].stats.present").value(1))
                .andExpect(jsonPath("$.students[2].stats.late").value(1));

        mockMvc.perform(get("/api/reports/groups/1").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-12-14"))
                .andExpect(jsonPath("$.to").value("2026-12-18"));
        verify(attendanceClient).getStatsByStudent(argThat(query -> query != null
                && LocalDate.of(2026, 12, 14).equals(query.getFrom())
                && LocalDate.of(2026, 12, 18).equals(query.getTo())));

        mockMvc.perform(get("/api/reports/groups/1").param("from", "2028-01-02").param("to", "2028-01-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        mockMvc.perform(get("/api/reports/groups/999").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Group not found with id 999"));
    }

    @Test
    @Order(6)
    void groupReportFallsBackToEmptyStatisticsForStudentsAndGroupsWithoutRecords() throws Exception {
        mockMvc.perform(get("/api/reports/groups/3").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(3))
                .andExpect(jsonPath("$.groupName").value("L3-INFO-A"))
                .andExpect(jsonPath("$.className").value("L3 Informatique"))
                .andExpect(jsonPath("$.stats.groupId").value(3))
                .andExpect(jsonPath("$.stats.total").value(0))
                .andExpect(jsonPath("$.stats.present").value(0))
                .andExpect(jsonPath("$.stats.absent").value(0))
                .andExpect(jsonPath("$.stats.presenceRate").value(0.0))
                .andExpect(jsonPath("$.stats.absenceRate").value(0.0))
                .andExpect(jsonPath("$.stats.justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$.studentCount").value(1))
                .andExpect(jsonPath("$.students", hasSize(1)))
                .andExpect(jsonPath("$.students[0].studentId").value(6))
                .andExpect(jsonPath("$.students[0].studentNumber").value("ETU006"))
                .andExpect(jsonPath("$.students[0].firstName").value("Thomas"))
                .andExpect(jsonPath("$.students[0].lastName").value("Petit"))
                .andExpect(jsonPath("$.students[0].stats.studentId").value(6))
                .andExpect(jsonPath("$.students[0].stats.totalSessions").value(0))
                .andExpect(jsonPath("$.students[0].stats.present").value(0))
                .andExpect(jsonPath("$.students[0].stats.late").value(0))
                .andExpect(jsonPath("$.students[0].stats.absent").value(0))
                .andExpect(jsonPath("$.students[0].stats.excused").value(0))
                .andExpect(jsonPath("$.students[0].stats.presenceRate").value(0.0))
                .andExpect(jsonPath("$.students[0].stats.absenceRate").value(0.0))
                .andExpect(jsonPath("$.students[0].stats.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.students[0].stats.atRisk").value(false));
    }

    @Test
    @Order(7)
    void subjectReportsAndTopAbsencesRanking() throws Exception {
        mockMvc.perform(get("/api/reports/subjects").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].subjectId").value(1))
                .andExpect(jsonPath("$[0].subjectCode").value("SPRING"))
                .andExpect(jsonPath("$[0].subjectName").value("Java EE & Spring Boot"))
                .andExpect(jsonPath("$[0].total").value(6))
                .andExpect(jsonPath("$[0].present").value(4))
                .andExpect(jsonPath("$[0].late").value(1))
                .andExpect(jsonPath("$[0].absent").value(1))
                .andExpect(jsonPath("$[0].excused").value(0))
                .andExpect(jsonPath("$[0].presenceRate").value(66.67))
                .andExpect(jsonPath("$[0].absenceRate").value(16.67))
                .andExpect(jsonPath("$[0].justifiedAbsenceRate").value(0.0))
                .andExpect(jsonPath("$[1].subjectId").value(2))
                .andExpect(jsonPath("$[1].subjectCode").value("DBA"))
                .andExpect(jsonPath("$[1].subjectName").value("Bases de donnees avancees"))
                .andExpect(jsonPath("$[1].absenceRate").value(50.0))
                .andExpect(jsonPath("$[2].subjectId").value(3))
                .andExpect(jsonPath("$[2].subjectCode").value("RES"))
                .andExpect(jsonPath("$[2].subjectName").value("Reseaux et Securite"))
                .andExpect(jsonPath("$[2].absenceRate").value(33.33));

        mockMvc.perform(get("/api/reports/subjects").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)));
        verify(attendanceClient).getStatsBySubject(argThat(query -> query != null
                && LocalDate.of(2026, 12, 14).equals(query.getFrom())
                && LocalDate.of(2026, 12, 18).equals(query.getTo())));

        mockMvc.perform(get("/api/reports/subjects").param("from", "2029-01-02").param("to", "2029-01-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        mockMvc.perform(get("/api/reports/subjects/top-absences").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limit").value(3))
                .andExpect(jsonPath("$.from").doesNotExist())
                .andExpect(jsonPath("$.to").doesNotExist())
                .andExpect(jsonPath("$.subjects", hasSize(3)))
                .andExpect(jsonPath("$.subjects[0].subjectId").value(2))
                .andExpect(jsonPath("$.subjects[0].subjectCode").value("DBA"))
                .andExpect(jsonPath("$.subjects[1].subjectId").value(3))
                .andExpect(jsonPath("$.subjects[1].subjectCode").value("RES"))
                .andExpect(jsonPath("$.subjects[2].subjectId").value(1))
                .andExpect(jsonPath("$.subjects[2].subjectCode").value("SPRING"));

        mockMvc.perform(get("/api/reports/subjects/top-absences").param("limit", "2")
                        .param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limit").value(2))
                .andExpect(jsonPath("$.from").value("2026-12-14"))
                .andExpect(jsonPath("$.to").value("2026-12-18"))
                .andExpect(jsonPath("$.subjects", hasSize(2)))
                .andExpect(jsonPath("$.subjects[0].subjectId").value(2))
                .andExpect(jsonPath("$.subjects[1].subjectId").value(3));

        mockMvc.perform(get("/api/reports/subjects/top-absences").param("limit", "10")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limit").value(10))
                .andExpect(jsonPath("$.subjects", hasSize(3)));

        mockMvc.perform(get("/api/reports/subjects/top-absences").param("limit", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'limit' must be between 1 and 50"));
        mockMvc.perform(get("/api/reports/subjects/top-absences").param("limit", "51")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'limit' must be between 1 and 50"));
        mockMvc.perform(get("/api/reports/subjects/top-absences").param("limit", "abc")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'limit'"));
    }

    @Test
    @Order(8)
    void periodReportIsGeneratedAndPersisted() throws Exception {
        mockMvc.perform(get("/api/reports/period").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Required parameter 'from' is missing"));
        mockMvc.perform(get("/api/reports/period").param("from", "2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Required parameter 'to' is missing"));
        mockMvc.perform(get("/api/reports/period").param("from", "2026-12-31").param("to", "2026-12-01")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' date must be before or equal to 'to' date"));

        assertEquals(0, reportRecordRepository.count());

        MvcResult result = mockMvc.perform(get("/api/reports/period").param("from", "2026-12-01").param("to", "2026-12-31")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportId").isNumber())
                .andExpect(jsonPath("$.generatedAt").exists())
                .andExpect(jsonPath("$.from").value("2026-12-01"))
                .andExpect(jsonPath("$.to").value("2026-12-31"))
                .andExpect(jsonPath("$.content.generatedAt").exists())
                .andExpect(jsonPath("$.content.from").value("2026-12-01"))
                .andExpect(jsonPath("$.content.to").value("2026-12-31"))
                .andExpect(jsonPath("$.content.summary.total").value(11))
                .andExpect(jsonPath("$.content.summary.absenceRate").value(36.36))
                .andExpect(jsonPath("$.content.summary.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.content.atRiskCount").value(2))
                .andExpect(jsonPath("$.content.atRiskStudents", hasSize(2)))
                .andExpect(jsonPath("$.content.atRiskStudents[0].studentNumber").value("ETU002"))
                .andExpect(jsonPath("$.content.groups", hasSize(2)))
                .andExpect(jsonPath("$.content.groups[0].groupName").value("L2-INFO-A"))
                .andExpect(jsonPath("$.content.subjects", hasSize(3)))
                .andExpect(jsonPath("$.content.subjects[0].subjectCode").value("SPRING"))
                .andReturn();
        JsonNode body = readJson(result);
        firstReportId = body.get("reportId").asLong();
        assertTrue(firstReportId > 0);

        ReportRecord stored = reportRecordRepository.findById(firstReportId).orElseThrow();
        assertEquals("PERIOD", stored.getType());
        assertEquals("Rapport de période du 2026-12-01 au 2026-12-31", stored.getTitle());
        assertEquals(FROM, stored.getFromDate());
        assertEquals(TO, stored.getToDate());
        assertEquals(1L, stored.getGeneratedBy());
        assertNotNull(stored.getGeneratedAt());
        assertNotNull(stored.getPayload());
        JsonNode payload = objectMapper.readTree(stored.getPayload());
        assertEquals(11, payload.get("summary").get("total").asInt());
        assertEquals("2026-12-01", payload.get("from").asText());
        assertEquals("2026-12-31", payload.get("to").asText());
        assertEquals(2, payload.get("atRiskStudents").size());
        assertEquals(2, payload.get("groups").size());
        assertEquals(3, payload.get("subjects").size());
        assertEquals(1, reportRecordRepository.count());
    }

    @Test
    @Order(9)
    void historyListsPersistedReportsAndReturnsFullContent() throws Exception {
        mockMvc.perform(get("/api/reports/history").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(firstReportId))
                .andExpect(jsonPath("$[0].type").value("PERIOD"))
                .andExpect(jsonPath("$[0].title").value("Rapport de période du 2026-12-01 au 2026-12-31"))
                .andExpect(jsonPath("$[0].fromDate").value("2026-12-01"))
                .andExpect(jsonPath("$[0].toDate").value("2026-12-31"))
                .andExpect(jsonPath("$[0].generatedBy").value(1))
                .andExpect(jsonPath("$[0].generatedAt").exists())
                .andExpect(jsonPath("$[0].targetId").doesNotExist())
                .andExpect(jsonPath("$[0].payload").doesNotExist());

        mockMvc.perform(get("/api/reports/history/" + firstReportId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstReportId))
                .andExpect(jsonPath("$.type").value("PERIOD"))
                .andExpect(jsonPath("$.title").value("Rapport de période du 2026-12-01 au 2026-12-31"))
                .andExpect(jsonPath("$.fromDate").value("2026-12-01"))
                .andExpect(jsonPath("$.toDate").value("2026-12-31"))
                .andExpect(jsonPath("$.generatedBy").value(1))
                .andExpect(jsonPath("$.content.summary.total").value(11))
                .andExpect(jsonPath("$.content.summary.thresholdPercent").value(25.0))
                .andExpect(jsonPath("$.content.from").value("2026-12-01"))
                .andExpect(jsonPath("$.content.to").value("2026-12-31"))
                .andExpect(jsonPath("$.content.atRiskStudents", hasSize(2)))
                .andExpect(jsonPath("$.content.groups", hasSize(2)))
                .andExpect(jsonPath("$.content.subjects", hasSize(3)))
                .andExpect(jsonPath("$.content.subjects[1].subjectCode").value("DBA"));

        MvcResult second = mockMvc.perform(get("/api/reports/period").param("from", "2026-12-14").param("to", "2026-12-18")
                        .header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportId").isNumber())
                .andExpect(jsonPath("$.content.from").value("2026-12-14"))
                .andExpect(jsonPath("$.content.to").value("2026-12-18"))
                .andReturn();
        secondReportId = readJson(second).get("reportId").asLong();
        assertTrue(secondReportId > firstReportId);
        assertEquals(2, reportRecordRepository.count());

        mockMvc.perform(get("/api/reports/history").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(secondReportId))
                .andExpect(jsonPath("$[0].title").value("Rapport de période du 2026-12-14 au 2026-12-18"))
                .andExpect(jsonPath("$[0].fromDate").value("2026-12-14"))
                .andExpect(jsonPath("$[0].toDate").value("2026-12-18"))
                .andExpect(jsonPath("$[1].id").value(firstReportId))
                .andExpect(jsonPath("$[1].fromDate").value("2026-12-01"))
                .andExpect(jsonPath("$[1].toDate").value("2026-12-31"));

        mockMvc.perform(get("/api/reports/history/" + secondReportId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(secondReportId))
                .andExpect(jsonPath("$.content.from").value("2026-12-14"))
                .andExpect(jsonPath("$.content.to").value("2026-12-18"))
                .andExpect(jsonPath("$.content.summary.total").value(11));

        mockMvc.perform(get("/api/reports/history/999").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Report not found with id 999"));
    }

    @Test
    @Order(10)
    void summaryToleratesUnavailableEnrichmentServices() throws Exception {
        when(studentClient.getStudent(2L)).thenThrow(new RuntimeException("student-service down"));
        when(studentClient.getStudentsByGroup(2L)).thenThrow(new RuntimeException("student-service down"));
        when(academicClient.getGroup(1L)).thenThrow(new RemoteResourceNotFoundException("Group not found with id 1"));
        when(academicClient.getSubject(1L)).thenThrow(new RuntimeException("academic-service down"));

        mockMvc.perform(get("/api/reports/summary").header(HttpHeaders.AUTHORIZATION, bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.total").value(11))
                .andExpect(jsonPath("$.atRiskCount").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].studentId").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].totalSessions").value(2))
                .andExpect(jsonPath("$.atRiskStudents[0].studentNumber").doesNotExist())
                .andExpect(jsonPath("$.atRiskStudents[0].firstName").doesNotExist())
                .andExpect(jsonPath("$.atRiskStudents[0].lastName").doesNotExist())
                .andExpect(jsonPath("$.atRiskStudents[1].studentId").value(5))
                .andExpect(jsonPath("$.atRiskStudents[1].studentNumber").value("ETU005"))
                .andExpect(jsonPath("$.atRiskStudents[1].firstName").value("Lea"))
                .andExpect(jsonPath("$.groups[0].groupId").value(1))
                .andExpect(jsonPath("$.groups[0].groupName").doesNotExist())
                .andExpect(jsonPath("$.groups[0].className").doesNotExist())
                .andExpect(jsonPath("$.groups[0].studentCount").value(3))
                .andExpect(jsonPath("$.groups[0].total").value(9))
                .andExpect(jsonPath("$.groups[1].groupId").value(2))
                .andExpect(jsonPath("$.groups[1].groupName").value("L2-INFO-B"))
                .andExpect(jsonPath("$.groups[1].className").value("L2 Informatique"))
                .andExpect(jsonPath("$.groups[1].studentCount").value(0))
                .andExpect(jsonPath("$.subjects[0].subjectId").value(1))
                .andExpect(jsonPath("$.subjects[0].subjectCode").doesNotExist())
                .andExpect(jsonPath("$.subjects[0].subjectName").doesNotExist())
                .andExpect(jsonPath("$.subjects[0].total").value(6))
                .andExpect(jsonPath("$.subjects[1].subjectCode").value("DBA"))
                .andExpect(jsonPath("$.subjects[1].subjectName").value("Bases de donnees avancees"))
                .andExpect(jsonPath("$.subjects[2].subjectCode").value("RES"));
    }
}
