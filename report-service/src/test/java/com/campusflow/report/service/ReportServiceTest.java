package com.campusflow.report.service;

import com.campusflow.common.exception.BadRequestException;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.security.SecurityUtils;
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
import com.campusflow.report.dto.GroupDetailReportResponse;
import com.campusflow.report.dto.PeriodReportResponse;
import com.campusflow.report.dto.ReportHistoryDetailResponse;
import com.campusflow.report.dto.ReportHistoryResponse;
import com.campusflow.report.dto.ReportSummaryResponse;
import com.campusflow.report.dto.StudentReportResponse;
import com.campusflow.report.dto.StudentStatsLine;
import com.campusflow.report.dto.SubjectRankingResponse;
import com.campusflow.report.dto.SubjectReportResponse;
import com.campusflow.report.entity.ReportRecord;
import com.campusflow.report.repository.ReportRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private AttendanceClient attendanceClient;
    @Mock
    private AcademicClient academicClient;
    @Mock
    private StudentClient studentClient;
    @Mock
    private ReportRecordRepository reportRecordRepository;

    private ObjectMapper objectMapper;
    private ReportService reportService;

    private static final LocalDate FROM = LocalDate.of(2026, 12, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        reportService = new ReportService(attendanceClient, academicClient, studentClient, reportRecordRepository, objectMapper);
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

    private RemoteStudentResponse student(long id, String number, String first, String last, Long groupId) {
        return new RemoteStudentResponse(id, number, first, last, first.toLowerCase() + "." + last.toLowerCase() + "@campusflow.com",
                "+33600000000", groupId);
    }

    private RemoteGroupResponse group(long id, String name, String className) {
        return new RemoteGroupResponse(id, name, 30, 1L, className, "L2", 1L);
    }

    private RemoteSubjectResponse subject(long id, String code, String name) {
        return new RemoteSubjectResponse(id, code, name, "Description " + code, 5, 1L);
    }

    private RemoteAttendanceResponse attendance(long id, long studentId, String status) {
        return new RemoteAttendanceResponse(id, studentId, 1L, 1L, 1L, LocalDate.of(2026, 12, 14), status, null, 1L, null);
    }

    private ReportRecord record(long id, String payload) {
        return ReportRecord.builder()
                .id(id)
                .type("PERIOD")
                .title("Rapport de période du 2026-12-01 au 2026-12-31")
                .fromDate(FROM)
                .toDate(TO)
                .targetId(2L)
                .payload(payload)
                .generatedBy(1L)
                .generatedAt(Instant.parse("2026-12-26T10:00:00Z"))
                .build();
    }

    @Test
    void getSummaryBuildsEnrichedReport() {
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getAtRiskStudents(any(StatsQuery.class))).thenReturn(List.of(
                studentStats(2, 2, 0, 0, 2, 0, 0.0, 100.0, 0.0, true),
                studentStats(5, 1, 0, 0, 1, 0, 0.0, 100.0, 0.0, true)));
        when(studentClient.getStudent(2L)).thenReturn(student(2, "ETU002", "Yassine", "Benali", 1L));
        when(studentClient.getStudent(5L)).thenReturn(student(5, "ETU005", "Lea", "Bernard", 2L));

        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of(
                groupStats(1, 9, 5, 1, 3, 0, 66.67, 33.33, 0.0),
                groupStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0)));
        when(academicClient.getGroup(1L)).thenReturn(group(1, "L2-INFO-A", "L2 Informatique"));
        when(academicClient.getGroup(2L)).thenReturn(group(2, "L2-INFO-B", "L2 Informatique"));
        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                student(1, "ETU001", "Alice", "Dupont", 1L),
                student(2, "ETU002", "Yassine", "Benali", 1L),
                student(3, "ETU003", "Chloe", "Martin", 1L)));
        when(studentClient.getStudentsByGroup(2L)).thenReturn(List.of(
                student(4, "ETU004", "Omar", "Haddad", 2L),
                student(5, "ETU005", "Lea", "Bernard", 2L)));

        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of(
                subjectStats(3, 3, 1, 1, 1, 0, 33.33, 33.33, 0.0),
                subjectStats(1, 6, 4, 1, 1, 0, 66.67, 16.67, 0.0),
                subjectStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0)));
        when(academicClient.getSubject(1L)).thenReturn(subject(1, "SPRING", "Java EE & Spring Boot"));
        when(academicClient.getSubject(2L)).thenReturn(subject(2, "DBA", "Bases de donnees avancees"));
        when(academicClient.getSubject(3L)).thenReturn(subject(3, "RES", "Reseaux et Securite"));

        ReportSummaryResponse response = reportService.getSummary(FROM, TO);

        assertNotNull(response.generatedAt());
        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        assertEquals(11, response.summary().total());
        assertEquals(54.55, response.summary().presenceRate());
        assertEquals(25.0, response.summary().thresholdPercent());
        assertEquals(2, response.atRiskCount());
        assertEquals(2, response.atRiskStudents().size());
        assertEquals(2L, response.atRiskStudents().get(0).studentId());
        assertEquals("ETU002", response.atRiskStudents().get(0).studentNumber());
        assertEquals("Yassine", response.atRiskStudents().get(0).firstName());
        assertEquals("Benali", response.atRiskStudents().get(0).lastName());
        assertEquals(2, response.atRiskStudents().get(0).totalSessions());
        assertEquals(2, response.atRiskStudents().get(0).absent());
        assertEquals(100.0, response.atRiskStudents().get(0).absenceRate());
        assertEquals(25.0, response.atRiskStudents().get(0).thresholdPercent());
        assertEquals("Lea", response.atRiskStudents().get(1).firstName());

        assertEquals(2, response.groups().size());
        assertEquals(1L, response.groups().get(0).groupId());
        assertEquals("L2-INFO-A", response.groups().get(0).groupName());
        assertEquals("L2 Informatique", response.groups().get(0).className());
        assertEquals(3, response.groups().get(0).studentCount());
        assertEquals(9, response.groups().get(0).total());
        assertEquals(33.33, response.groups().get(0).absenceRate());
        assertEquals("L2-INFO-B", response.groups().get(1).groupName());
        assertEquals(2, response.groups().get(1).studentCount());

        assertEquals(List.of(1L, 2L, 3L), response.subjects().stream().map(SubjectReportResponse::subjectId).toList());
        assertEquals("SPRING", response.subjects().get(0).subjectCode());
        assertEquals("Java EE & Spring Boot", response.subjects().get(0).subjectName());
        assertEquals(6, response.subjects().get(0).total());
        assertEquals("DBA", response.subjects().get(1).subjectCode());
        assertEquals("RES", response.subjects().get(2).subjectCode());

        ArgumentCaptor<StatsQuery> queryCaptor = ArgumentCaptor.forClass(StatsQuery.class);
        verify(attendanceClient, Mockito.times(1)).getSummary(queryCaptor.capture());
        assertEquals(FROM, queryCaptor.getValue().getFrom());
        assertEquals(TO, queryCaptor.getValue().getTo());
    }

    @Test
    void getSummaryToleratesEnrichmentFailures() {
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getAtRiskStudents(any(StatsQuery.class)))
                .thenReturn(List.of(studentStats(99, 1, 0, 0, 1, 0, 0.0, 100.0, 0.0, true)));
        when(studentClient.getStudent(99L)).thenThrow(new RuntimeException("student-service unavailable"));
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class)))
                .thenReturn(List.of(groupStats(99, 1, 0, 0, 1, 0, 0.0, 100.0, 0.0)));
        when(academicClient.getGroup(99L)).thenThrow(new RemoteResourceNotFoundException("Group not found with id 99"));
        when(studentClient.getStudentsByGroup(99L)).thenThrow(new RuntimeException("student-service unavailable"));
        when(attendanceClient.getStatsBySubject(any(StatsQuery.class)))
                .thenReturn(List.of(subjectStats(99, 1, 0, 0, 1, 0, 0.0, 100.0, 0.0)));
        when(academicClient.getSubject(99L)).thenThrow(new RemoteResourceNotFoundException("Subject not found with id 99"));

        ReportSummaryResponse response = reportService.getSummary(null, null);

        assertNull(response.from());
        assertNull(response.to());
        assertNull(response.atRiskStudents().get(0).studentNumber());
        assertNull(response.atRiskStudents().get(0).firstName());
        assertNull(response.atRiskStudents().get(0).lastName());
        assertEquals(99L, response.atRiskStudents().get(0).studentId());
        assertNull(response.groups().get(0).groupName());
        assertNull(response.groups().get(0).className());
        assertEquals(0, response.groups().get(0).studentCount());
        assertEquals(99L, response.groups().get(0).groupId());
        assertNull(response.subjects().get(0).subjectCode());
        assertNull(response.subjects().get(0).subjectName());
        assertEquals(99L, response.subjects().get(0).subjectId());
    }

    @Test
    void getSummaryRejectsInvalidRange() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> reportService.getSummary(TO, FROM));
        assertEquals("'from' date must be before or equal to 'to' date", ex.getMessage());
        verifyNoInteractions(attendanceClient, academicClient, studentClient, reportRecordRepository);
    }

    @Test
    void getStudentReportAggregatesIdentityStatsAndHistory() {
        when(studentClient.getStudent(2L)).thenReturn(student(2, "ETU002", "Yassine", "Benali", 1L));
        when(attendanceClient.getStudentStats(org.mockito.ArgumentMatchers.eq(2L), any(StatsQuery.class)))
                .thenReturn(studentStats(2, 2, 0, 0, 2, 0, 0.0, 100.0, 0.0, true));
        when(attendanceClient.getStudentAttendances(2L)).thenReturn(List.of(
                attendance(2, 2, "ABSENT"), attendance(5, 2, "ABSENT")));

        StudentReportResponse response = reportService.getStudentReport(2L, FROM, TO);

        assertNotNull(response.generatedAt());
        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        assertEquals(2L, response.studentId());
        assertEquals("ETU002", response.studentNumber());
        assertEquals("Yassine", response.firstName());
        assertEquals("Benali", response.lastName());
        assertEquals("yassine.benali@campusflow.com", response.email());
        assertEquals(1L, response.groupId());
        assertEquals(2, response.stats().absent());
        assertEquals(100.0, response.stats().absenceRate());
        assertTrue(response.stats().atRisk());
        assertEquals(2, response.attendances().size());
        assertEquals("ABSENT", response.attendances().get(0).status());

        assertThrows(BadRequestException.class, () -> reportService.getStudentReport(2L, FROM, TO.minusYears(2)));
    }

    @Test
    void getGroupReportBuildsPerStudentLinesAndUsesGroupStats() {
        when(academicClient.getGroup(1L)).thenReturn(group(1, "L2-INFO-A", "L2 Informatique"));
        when(studentClient.getStudentsByGroup(1L)).thenReturn(List.of(
                student(1, "ETU001", "Alice", "Dupont", 1L),
                student(2, "ETU002", "Yassine", "Benali", 1L),
                student(3, "ETU003", "Chloe", "Martin", 1L)));
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getStatsByStudent(any(StatsQuery.class))).thenReturn(List.of(
                studentStats(1, 3, 2, 0, 0, 1, 66.67, 0.0, 33.33, false),
                studentStats(2, 2, 0, 0, 2, 0, 0.0, 100.0, 0.0, true)));
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of(
                groupStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0),
                groupStats(1, 9, 5, 1, 3, 0, 66.67, 33.33, 0.0)));

        GroupDetailReportResponse response = reportService.getGroupReport(1L, FROM, TO);

        assertNotNull(response.generatedAt());
        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        assertEquals(1L, response.groupId());
        assertEquals("L2-INFO-A", response.groupName());
        assertEquals("L2 Informatique", response.className());
        assertEquals(9, response.stats().total());
        assertEquals(3, response.stats().absent());
        assertEquals(3, response.studentCount());
        assertEquals(3, response.students().size());

        StudentStatsLine first = response.students().get(0);
        assertEquals(1L, first.studentId());
        assertEquals("ETU001", first.studentNumber());
        assertEquals("Alice", first.firstName());
        assertEquals("Dupont", first.lastName());
        assertEquals(3, first.stats().totalSessions());
        assertFalse(first.stats().atRisk());

        StudentStatsLine second = response.students().get(1);
        assertEquals(2L, second.studentId());
        assertEquals(100.0, second.stats().absenceRate());
        assertTrue(second.stats().atRisk());

        StudentStatsLine third = response.students().get(2);
        assertEquals(3L, third.studentId());
        assertEquals(0, third.stats().totalSessions());
        assertEquals(0.0, third.stats().absenceRate());
        assertEquals(25.0, third.stats().thresholdPercent());
        assertFalse(third.stats().atRisk());
    }

    @Test
    void getGroupReportFallsBackToEmptyGroupStatsWhenNoStatsExist() {
        when(academicClient.getGroup(9L)).thenReturn(group(9, "L3-INFO-A", "L3 Informatique"));
        when(studentClient.getStudentsByGroup(9L)).thenReturn(List.of());
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getStatsByStudent(any(StatsQuery.class))).thenReturn(List.of());
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of());

        GroupDetailReportResponse response = reportService.getGroupReport(9L, FROM, TO);

        assertEquals(9L, response.groupId());
        assertEquals("L3-INFO-A", response.groupName());
        assertEquals(0, response.studentCount());
        assertTrue(response.students().isEmpty());
        assertEquals(9L, response.stats().groupId());
        assertEquals(0, response.stats().total());
        assertEquals(0.0, response.stats().absenceRate());
    }

    @Test
    void getSubjectReportsEnrichesAndSortsSubjects() {
        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of(
                subjectStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0),
                subjectStats(1, 6, 4, 1, 1, 0, 66.67, 16.67, 0.0)));
        when(academicClient.getSubject(1L)).thenReturn(subject(1, "SPRING", "Java EE & Spring Boot"));
        when(academicClient.getSubject(2L)).thenReturn(subject(2, "DBA", "Bases de donnees avancees"));

        List<SubjectReportResponse> reports = reportService.getSubjectReports(null, null);

        assertEquals(2, reports.size());
        assertEquals(1L, reports.get(0).subjectId());
        assertEquals("SPRING", reports.get(0).subjectCode());
        assertEquals("Java EE & Spring Boot", reports.get(0).subjectName());
        assertEquals(66.67, reports.get(0).presenceRate());
        assertEquals(2L, reports.get(1).subjectId());
        assertEquals("DBA", reports.get(1).subjectCode());

        assertThrows(BadRequestException.class, () -> reportService.getSubjectReports(TO, FROM));
    }

    @Test
    void getTopAbsencesSubjectsValidatesLimitAndRanksSubjects() {
        BadRequestException zeroLimit = assertThrows(BadRequestException.class,
                () -> reportService.getTopAbsencesSubjects(0, FROM, TO));
        assertEquals("'limit' must be between 1 and 50", zeroLimit.getMessage());
        BadRequestException highLimit = assertThrows(BadRequestException.class,
                () -> reportService.getTopAbsencesSubjects(51, FROM, TO));
        assertEquals("'limit' must be between 1 and 50", highLimit.getMessage());
        verifyNoInteractions(attendanceClient);

        BadRequestException range = assertThrows(BadRequestException.class,
                () -> reportService.getTopAbsencesSubjects(3, TO, FROM));
        assertEquals("'from' date must be before or equal to 'to' date", range.getMessage());

        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of(
                subjectStats(1, 6, 4, 1, 1, 0, 66.67, 16.67, 0.0),
                subjectStats(2, 2, 1, 0, 1, 0, 50.0, 50.0, 0.0),
                subjectStats(3, 5, 2, 1, 2, 0, 40.0, 40.0, 0.0),
                subjectStats(4, 2, 0, 1, 1, 0, 0.0, 50.0, 0.0)));
        when(academicClient.getSubject(1L)).thenReturn(subject(1, "SPRING", "Java EE & Spring Boot"));
        when(academicClient.getSubject(2L)).thenReturn(subject(2, "DBA", "Bases de donnees avancees"));
        when(academicClient.getSubject(3L)).thenReturn(subject(3, "RES", "Reseaux et Securite"));
        when(academicClient.getSubject(4L)).thenReturn(subject(4, "ALGO", "Algorithmique"));

        SubjectRankingResponse response = reportService.getTopAbsencesSubjects(10, FROM, TO);

        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        assertEquals(10, response.limit());
        assertNotNull(response.generatedAt());
        assertEquals(List.of(3L, 2L, 4L, 1L), response.subjects().stream().map(SubjectReportResponse::subjectId).toList());
        assertEquals("RES", response.subjects().get(0).subjectCode());
        assertEquals("ALGO", response.subjects().get(2).subjectCode());

        SubjectRankingResponse limited = reportService.getTopAbsencesSubjects(2, FROM, TO);
        assertEquals(2, limited.limit());
        assertEquals(List.of(3L, 2L), limited.subjects().stream().map(SubjectReportResponse::subjectId).toList());
    }

    @Test
    void generatePeriodReportPersistsSerializedSummary() throws Exception {
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getAtRiskStudents(any(StatsQuery.class))).thenReturn(List.of());
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of());
        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of());
        when(reportRecordRepository.save(any(ReportRecord.class))).thenAnswer(invocation -> {
            ReportRecord saved = invocation.getArgument(0);
            saved.setId(1L);
            return saved;
        });

        PeriodReportResponse response;
        try (MockedStatic<SecurityUtils> security = Mockito.mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser)
                    .thenReturn(new AuthenticatedUser(1L, "admin@campusflow.com", "ADMIN", null, null));
            response = reportService.generatePeriodReport(FROM, TO);
        }

        assertEquals(1L, response.reportId());
        assertNotNull(response.generatedAt());
        assertEquals(FROM, response.from());
        assertEquals(TO, response.to());
        assertEquals(11, response.content().summary().total());
        assertEquals(0, response.content().atRiskCount());

        ArgumentCaptor<ReportRecord> captor = ArgumentCaptor.forClass(ReportRecord.class);
        verify(reportRecordRepository).save(captor.capture());
        ReportRecord saved = captor.getValue();
        assertEquals("PERIOD", saved.getType());
        assertEquals("Rapport de période du 2026-12-01 au 2026-12-31", saved.getTitle());
        assertEquals(FROM, saved.getFromDate());
        assertEquals(TO, saved.getToDate());
        assertEquals(1L, saved.getGeneratedBy());
        assertNotNull(saved.getGeneratedAt());
        assertNotNull(saved.getPayload());
        var payload = objectMapper.readTree(saved.getPayload());
        assertEquals(11, payload.get("summary").get("total").asInt());
        assertEquals("2026-12-01", payload.get("from").asText());
        assertEquals("2026-12-31", payload.get("to").asText());
    }

    @Test
    void generatePeriodReportRejectsMissingDates() {
        BadRequestException missingFrom = assertThrows(BadRequestException.class,
                () -> reportService.generatePeriodReport(null, TO));
        assertEquals("Both 'from' and 'to' dates are required for a period report", missingFrom.getMessage());
        BadRequestException missingTo = assertThrows(BadRequestException.class,
                () -> reportService.generatePeriodReport(FROM, null));
        assertEquals("Both 'from' and 'to' dates are required for a period report", missingTo.getMessage());
        verifyNoInteractions(attendanceClient, reportRecordRepository);
        verify(reportRecordRepository, never()).save(any());
    }

    @Test
    void generatePeriodReportWrapsSerializationFailure() throws Exception {
        ObjectMapper failingMapper = Mockito.mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new JsonProcessingException("boom") { });
        ReportService serviceWithFailingMapper = new ReportService(attendanceClient, academicClient, studentClient,
                reportRecordRepository, failingMapper);
        when(attendanceClient.getSummary(any(StatsQuery.class))).thenReturn(summary());
        when(attendanceClient.getAtRiskStudents(any(StatsQuery.class))).thenReturn(List.of());
        when(attendanceClient.getStatsByGroup(any(StatsQuery.class))).thenReturn(List.of());
        when(attendanceClient.getStatsBySubject(any(StatsQuery.class))).thenReturn(List.of());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> serviceWithFailingMapper.generatePeriodReport(FROM, TO));
        assertEquals("Unable to serialize the period report", ex.getMessage());
        verifyNoInteractions(reportRecordRepository);
    }

    @Test
    void getHistoryMapsStoredRecordsMostRecentFirst() {
        ReportRecord first = record(2L, "{\"summary\":{\"total\":11}}");
        first.setGeneratedAt(Instant.parse("2026-12-26T10:00:00Z"));
        ReportRecord second = record(1L, "{}");
        second.setGeneratedAt(Instant.parse("2026-12-25T09:00:00Z"));
        when(reportRecordRepository.findAllByOrderByGeneratedAtDescIdDesc()).thenReturn(List.of(first, second));

        List<ReportHistoryResponse> history = reportService.getHistory();

        assertEquals(2, history.size());
        assertEquals(2L, history.get(0).id());
        assertEquals("PERIOD", history.get(0).type());
        assertEquals("Rapport de période du 2026-12-01 au 2026-12-31", history.get(0).title());
        assertEquals(FROM, history.get(0).fromDate());
        assertEquals(TO, history.get(0).toDate());
        assertEquals(2L, history.get(0).targetId());
        assertEquals(1L, history.get(0).generatedBy());
        assertEquals(Instant.parse("2026-12-26T10:00:00Z"), history.get(0).generatedAt());
        assertEquals(1L, history.get(1).id());
    }

    @Test
    void getHistoryByIdReturnsParsedContent() {
        when(reportRecordRepository.findById(1L))
                .thenReturn(Optional.of(record(1L, "{\"summary\":{\"total\":11},\"from\":\"2026-12-01\"}")));
        when(reportRecordRepository.findById(999L)).thenReturn(Optional.empty());

        ReportHistoryDetailResponse detail = reportService.getHistoryById(1L);

        assertEquals(1L, detail.id());
        assertEquals("PERIOD", detail.type());
        assertEquals("Rapport de période du 2026-12-01 au 2026-12-31", detail.title());
        assertEquals(FROM, detail.fromDate());
        assertEquals(TO, detail.toDate());
        assertEquals(2L, detail.targetId());
        assertEquals(1L, detail.generatedBy());
        assertEquals(Instant.parse("2026-12-26T10:00:00Z"), detail.generatedAt());
        assertEquals(11, detail.content().get("summary").get("total").asInt());
        assertEquals("2026-12-01", detail.content().get("from").asText());

        ResourceNotFoundException notFound = assertThrows(ResourceNotFoundException.class,
                () -> reportService.getHistoryById(999L));
        assertEquals("Report not found with id 999", notFound.getMessage());
    }

    @Test
    void getHistoryByIdWrapsCorruptedPayload() {
        when(reportRecordRepository.findById(5L)).thenReturn(Optional.of(record(5L, "not-json")));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> reportService.getHistoryById(5L));
        assertEquals("Stored report payload is not readable", ex.getMessage());
    }
}
