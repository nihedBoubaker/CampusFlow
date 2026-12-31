package com.campusflow.report.controller;

import com.campusflow.report.dto.GroupDetailReportResponse;
import com.campusflow.report.dto.PeriodReportResponse;
import com.campusflow.report.dto.ReportHistoryDetailResponse;
import com.campusflow.report.dto.ReportHistoryResponse;
import com.campusflow.report.dto.ReportSummaryResponse;
import com.campusflow.report.dto.StudentReportResponse;
import com.campusflow.report.dto.SubjectRankingResponse;
import com.campusflow.report.dto.SubjectReportResponse;
import com.campusflow.report.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
@Tag(name = "Reports", description = "Attendance reports by student, group, subject and period (ADMIN only). Data is aggregated in real time from attendance-service, academic-service and student-service.")
// Endpoints REST des rapports de présence (ADMIN uniquement) : synthèse, étudiant, groupe, matière, période et historique.
public class ReportController {

    private final ReportService reportService;

    @GetMapping("/summary")
    @Operation(summary = "Global attendance report", description = "Global summary with rates, students exceeding the absence threshold, statistics per group and per subject. Optional period filter from/to (format yyyy-MM-dd).")
    public ReportSummaryResponse getSummary(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getSummary(from, to);
    }

    @GetMapping("/students/{studentId}")
    @Operation(summary = "Report for one student", description = "Student identity (student-service), statistics (attendance-service) and complete attendance history. Optional period filter from/to.")
    public StudentReportResponse getStudentReport(@PathVariable Long studentId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getStudentReport(studentId, from, to);
    }

    @GetMapping("/groups/{groupId}")
    @Operation(summary = "Report for one group", description = "Group identity (academic-service), member list (student-service), group statistics and per-student statistics (attendance-service). Optional period filter from/to.")
    public GroupDetailReportResponse getGroupReport(@PathVariable Long groupId,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getGroupReport(groupId, from, to);
    }

    @GetMapping("/subjects")
    @Operation(summary = "Attendance report per subject", description = "Statistics per subject enriched with subject code and name from academic-service. Optional period filter from/to.")
    public List<SubjectReportResponse> getSubjectReports(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getSubjectReports(from, to);
    }

    @GetMapping("/subjects/top-absences")
    @Operation(summary = "Subjects with the most unjustified absences", description = "Ranking of subjects ordered by number of ABSENT records (descending), then by absence rate. limit must be between 1 and 50 (default 3).")
    public SubjectRankingResponse getTopAbsenceSubjects(@Parameter(description = "Maximum number of subjects to return (1-50)") @RequestParam(defaultValue = "3") int limit,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.getTopAbsencesSubjects(limit, from, to);
    }

    @GetMapping("/period")
    @Operation(summary = "Generate and persist a period report", description = "Builds the global report for the mandatory period [from, to], persists it in the report_history table of campusflow_report with its JSON content and returns the stored report id. The stored report can be retrieved later through /api/reports/history/{id}.")
    public PeriodReportResponse generatePeriodReport(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.generatePeriodReport(from, to);
    }

    @GetMapping("/history")
    @Operation(summary = "List previously generated reports", description = "Reports persisted in the report_history table, most recent first.")
    public List<ReportHistoryResponse> getHistory() {
        return reportService.getHistory();
    }

    @GetMapping("/history/{id}")
    @Operation(summary = "Get a persisted report with its full content")
    public ReportHistoryDetailResponse getHistoryById(@PathVariable Long id) {
        return reportService.getHistoryById(id);
    }
}
