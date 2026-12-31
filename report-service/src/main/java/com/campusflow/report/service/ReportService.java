package com.campusflow.report.service;

import com.campusflow.common.exception.BadRequestException;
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
import com.campusflow.report.dto.GroupReportResponse;
import com.campusflow.report.dto.PeriodReportResponse;
import com.campusflow.report.dto.ReportHistoryDetailResponse;
import com.campusflow.report.dto.ReportHistoryResponse;
import com.campusflow.report.dto.ReportSummaryResponse;
import com.campusflow.report.dto.StudentAtRiskResponse;
import com.campusflow.report.dto.StudentReportResponse;
import com.campusflow.report.dto.StudentStatsLine;
import com.campusflow.report.dto.SubjectRankingResponse;
import com.campusflow.report.dto.SubjectReportResponse;
import com.campusflow.report.entity.ReportRecord;
import com.campusflow.report.repository.ReportRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ReportService {

    private final AttendanceClient attendanceClient;
    private final AcademicClient academicClient;
    private final StudentClient studentClient;
    private final ReportRecordRepository reportRecordRepository;
    private final ObjectMapper objectMapper;

    public ReportService(AttendanceClient attendanceClient,
                         AcademicClient academicClient,
                         StudentClient studentClient,
                         ReportRecordRepository reportRecordRepository,
                         ObjectMapper objectMapper) {
        this.attendanceClient = attendanceClient;
        this.academicClient = academicClient;
        this.studentClient = studentClient;
        this.reportRecordRepository = reportRecordRepository;
        this.objectMapper = objectMapper;
    }

    // Agrège en temps réel la synthèse, les étudiants à risque et les statistiques par groupe et par matière via OpenFeign.
    public ReportSummaryResponse getSummary(LocalDate from, LocalDate to) {
        validateRange(from, to);
        StatsQuery query = new StatsQuery(from, to);
        RemoteStatsSummary summary = attendanceClient.getSummary(query);
        List<RemoteStudentStats> atRisk = attendanceClient.getAtRiskStudents(query);
        List<StudentAtRiskResponse> atRiskStudents = atRisk.stream()
                .map(stats -> {
                    RemoteStudentResponse student = safeStudent(stats.studentId());
                    return new StudentAtRiskResponse(
                            stats.studentId(),
                            student == null ? null : student.studentNumber(),
                            student == null ? null : student.firstName(),
                            student == null ? null : student.lastName(),
                            stats.totalSessions(),
                            stats.absent(),
                            stats.absenceRate(),
                            stats.thresholdPercent());
                })
                .toList();
        List<GroupReportResponse> groups = attendanceClient.getStatsByGroup(query).stream()
                .map(this::toGroupReport)
                .toList();
        List<SubjectReportResponse> subjects = buildSubjectReports(query);
        return new ReportSummaryResponse(Instant.now(), from, to, summary, atRiskStudents.size(), atRiskStudents, groups, subjects);
    }

    public StudentReportResponse getStudentReport(Long studentId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        RemoteStudentResponse student = studentClient.getStudent(studentId);
        RemoteStudentStats stats = attendanceClient.getStudentStats(studentId, new StatsQuery(from, to));
        List<RemoteAttendanceResponse> attendances = attendanceClient.getStudentAttendances(studentId);
        return new StudentReportResponse(Instant.now(), from, to, studentId, student.studentNumber(),
                student.firstName(), student.lastName(), student.email(), student.groupId(), stats, attendances);
    }

    // Combine les données de trois services : groupe (academic), membres (student), statistiques (attendance).
    public GroupDetailReportResponse getGroupReport(Long groupId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        StatsQuery query = new StatsQuery(from, to);
        RemoteGroupResponse group = academicClient.getGroup(groupId);
        List<RemoteStudentResponse> members = studentClient.getStudentsByGroup(groupId);
        double thresholdPercent = attendanceClient.getSummary(query).thresholdPercent();
        Map<Long, RemoteStudentStats> statsByStudent = attendanceClient.getStatsByStudent(query).stream()
                .collect(Collectors.toMap(RemoteStudentStats::studentId, Function.identity(), (first, second) -> first));
        List<StudentStatsLine> lines = members.stream()
                .map(member -> new StudentStatsLine(member.id(), member.studentNumber(), member.firstName(), member.lastName(),
                        statsByStudent.getOrDefault(member.id(), emptyStudentStats(member.id(), thresholdPercent))))
                .toList();
        RemoteGroupStats groupStats = attendanceClient.getStatsByGroup(query).stream()
                .filter(stats -> groupId.equals(stats.groupId()))
                .findFirst()
                .orElseGet(() -> new RemoteGroupStats(groupId, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0));
        return new GroupDetailReportResponse(Instant.now(), from, to, groupId, group.name(), group.className(),
                groupStats, members.size(), lines);
    }

    public List<SubjectReportResponse> getSubjectReports(LocalDate from, LocalDate to) {
        validateRange(from, to);
        return buildSubjectReports(new StatsQuery(from, to));
    }

    public SubjectRankingResponse getTopAbsencesSubjects(int limit, LocalDate from, LocalDate to) {
        if (limit < 1 || limit > 50) {
            throw new BadRequestException("'limit' must be between 1 and 50");
        }
        validateRange(from, to);
        List<SubjectReportResponse> ranking = buildSubjectReports(new StatsQuery(from, to)).stream()
                .sorted(Comparator.comparingInt(SubjectReportResponse::absent).reversed()
                        .thenComparing(Comparator.comparingDouble(SubjectReportResponse::absenceRate).reversed())
                        .thenComparing(SubjectReportResponse::subjectId))
                .limit(limit)
                .toList();
        return new SubjectRankingResponse(Instant.now(), from, to, limit, ranking);
    }

    // Génère la synthèse sur [from, to], la sérialise en JSON et la persiste dans report_history.
    public PeriodReportResponse generatePeriodReport(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new BadRequestException("Both 'from' and 'to' dates are required for a period report");
        }
        validateRange(from, to);
        ReportSummaryResponse content = getSummary(from, to);
        String payload;
        try {
            payload = objectMapper.writeValueAsString(content);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize the period report", ex);
        }
        AuthenticatedUser current = SecurityUtils.getCurrentUser();
        ReportRecord record = reportRecordRepository.save(ReportRecord.builder()
                .type("PERIOD")
                .title("Rapport de période du " + from + " au " + to)
                .fromDate(from)
                .toDate(to)
                .payload(payload)
                .generatedBy(current.userId())
                .generatedAt(Instant.now())
                .build());
        return new PeriodReportResponse(record.getId(), record.getGeneratedAt(), from, to, content);
    }

    public List<ReportHistoryResponse> getHistory() {
        return reportRecordRepository.findAllByOrderByGeneratedAtDescIdDesc().stream()
                .map(record -> new ReportHistoryResponse(record.getId(), record.getType(), record.getTitle(),
                        record.getFromDate(), record.getToDate(), record.getTargetId(), record.getGeneratedBy(), record.getGeneratedAt()))
                .toList();
    }

    public ReportHistoryDetailResponse getHistoryById(Long id) {
        ReportRecord record = reportRecordRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Report not found with id " + id));
        JsonNode content;
        try {
            content = objectMapper.readTree(record.getPayload());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored report payload is not readable", ex);
        }
        return new ReportHistoryDetailResponse(record.getId(), record.getType(), record.getTitle(), record.getFromDate(),
                record.getToDate(), record.getTargetId(), record.getGeneratedBy(), record.getGeneratedAt(), content);
    }

    // Complète les statistiques de présence par matière avec le code et le libellé fournis par academic-service.
    private List<SubjectReportResponse> buildSubjectReports(StatsQuery query) {
        return attendanceClient.getStatsBySubject(query).stream()
                .sorted(Comparator.comparing(RemoteSubjectStats::subjectId))
                .map(stats -> {
                    RemoteSubjectResponse subject = safeSubject(stats.subjectId());
                    return new SubjectReportResponse(
                            stats.subjectId(),
                            subject == null ? null : subject.code(),
                            subject == null ? null : subject.name(),
                            stats.total(), stats.present(), stats.late(), stats.absent(), stats.excused(),
                            stats.presenceRate(), stats.absenceRate(), stats.justifiedAbsenceRate());
                })
                .toList();
    }

    private GroupReportResponse toGroupReport(RemoteGroupStats stats) {
        RemoteGroupResponse group = safeGroup(stats.groupId());
        int studentCount = safeGroupStudentCount(stats.groupId());
        return new GroupReportResponse(
                stats.groupId(),
                group == null ? null : group.name(),
                group == null ? null : group.className(),
                studentCount,
                stats.total(), stats.present(), stats.late(), stats.absent(), stats.excused(),
                stats.presenceRate(), stats.absenceRate(), stats.justifiedAbsenceRate());
    }

    private RemoteStudentStats emptyStudentStats(Long studentId, double thresholdPercent) {
        return new RemoteStudentStats(studentId, 0, 0, 0, 0, 0, 0.0, 0.0, 0.0, thresholdPercent, false);
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("'from' date must be before or equal to 'to' date");
        }
    }

    // Enrichissements tolérants aux pannes : si un service distant ne répond pas, le rapport reste généré sans ce champ.
    private RemoteStudentResponse safeStudent(Long studentId) {
        try {
            return studentClient.getStudent(studentId);
        } catch (Exception ex) {
            log.warn("Unable to enrich student {} from student-service: {}", studentId, ex.getMessage());
            return null;
        }
    }

    private RemoteGroupResponse safeGroup(Long groupId) {
        try {
            return academicClient.getGroup(groupId);
        } catch (Exception ex) {
            log.warn("Unable to enrich group {} from academic-service: {}", groupId, ex.getMessage());
            return null;
        }
    }

    private int safeGroupStudentCount(Long groupId) {
        try {
            return studentClient.getStudentsByGroup(groupId).size();
        } catch (Exception ex) {
            log.warn("Unable to count students of group {} from student-service: {}", groupId, ex.getMessage());
            return 0;
        }
    }

    private RemoteSubjectResponse safeSubject(Long subjectId) {
        try {
            return academicClient.getSubject(subjectId);
        } catch (Exception ex) {
            log.warn("Unable to enrich subject {} from academic-service: {}", subjectId, ex.getMessage());
            return null;
        }
    }
}
