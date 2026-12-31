package com.campusflow.attendance.controller;

import com.campusflow.attendance.dto.AttendanceRequest;
import com.campusflow.attendance.dto.AttendanceResponse;
import com.campusflow.attendance.dto.AttendanceUpdateRequest;
import com.campusflow.attendance.dto.ExcuseRequest;
import com.campusflow.attendance.dto.GroupStatsResponse;
import com.campusflow.attendance.dto.StatsSummaryResponse;
import com.campusflow.attendance.dto.StudentStatsResponse;
import com.campusflow.attendance.dto.SubjectStatsResponse;
import com.campusflow.attendance.service.AttendanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
@Tag(name = "Attendance", description = "Attendance records, statistics, absence threshold detection and justified absences")
// Couche REST de la gestion des présences : saisie, consultation, statistiques et marquage EXCUSED.
public class AttendanceController {

    private final AttendanceService attendanceService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Record the attendance of a student for a session (PROFESSOR only)",
            description = "The professor must be the one assigned to the session (verified via academic-service). The student must exist and belong to the session group (verified via student-service). A second record for the same student and session is refused with 409. An ABSENT status triggers student and administrator notifications.")
    public AttendanceResponse create(@Valid @RequestBody AttendanceRequest request) {
        return attendanceService.create(request);
    }

    @GetMapping
    @Operation(summary = "List all attendance records (ADMIN)")
    public List<AttendanceResponse> findAll() {
        return attendanceService.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an attendance record by id", description = "ADMIN and professors (own sessions) can read any record; a STUDENT can only read their own records.")
    public AttendanceResponse findById(@PathVariable Long id) {
        return attendanceService.findById(id);
    }

    @GetMapping("/student/{studentId}")
    @Operation(summary = "Attendance history of a student", description = "ADMIN/PROFESSOR, or the STUDENT themself.")
    public List<AttendanceResponse> findByStudent(@PathVariable Long studentId) {
        return attendanceService.findByStudent(studentId);
    }

    @GetMapping("/student/{studentId}/history")
    @Operation(summary = "Attendance history of a student (alias of /student/{studentId})")
    public List<AttendanceResponse> history(@PathVariable Long studentId) {
        return attendanceService.findByStudent(studentId);
    }

    @GetMapping("/course/{courseId}")
    @Operation(summary = "Attendance records of a course/subject (ADMIN, PROFESSOR)", description = "courseId is the subject identifier.")
    public List<AttendanceResponse> findByCourse(@PathVariable Long courseId) {
        return attendanceService.findBySubject(courseId);
    }

    @GetMapping("/group/{groupId}")
    @Operation(summary = "Attendance records of a group (ADMIN, PROFESSOR)")
    public List<AttendanceResponse> findByGroup(@PathVariable Long groupId) {
        return attendanceService.findByGroup(groupId);
    }

    @GetMapping("/session/{sessionId}")
    @Operation(summary = "Attendance records of a session (ADMIN, PROFESSOR)")
    public List<AttendanceResponse> findBySession(@PathVariable Long sessionId) {
        return attendanceService.findBySession(sessionId);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an attendance record (PROFESSOR of the session or ADMIN)", description = "A STUDENT is never allowed to modify an attendance status. A status change to ABSENT triggers notifications.")
    public AttendanceResponse update(@PathVariable Long id, @Valid @RequestBody AttendanceUpdateRequest request) {
        return attendanceService.update(id, request);
    }

    @PutMapping("/{id}/excuse")
    @Operation(summary = "Mark an absence as justified / EXCUSED (ADMIN)", description = "Used by justification-service after approval of a justification. Idempotent.")
    // Endpoint appelé par justification-service (rôle ADMIN) pour transformer une absence en EXCUSED.
    public AttendanceResponse excuse(@PathVariable Long id, @RequestBody(required = false) ExcuseRequest request) {
        return attendanceService.excuse(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an attendance record (ADMIN)")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        attendanceService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/student/{studentId}/stats")
    @Operation(summary = "Attendance statistics of a student", description = "presenceRate=(PRESENT+LATE)/total, absenceRate=ABSENT/total (unjustified only), justifiedAbsenceRate=EXCUSED/total. atRisk is true when absenceRate exceeds the configured threshold.")
    public StudentStatsResponse getStudentStats(@PathVariable Long studentId,
                                                @Parameter(description = "Start date (inclusive), format yyyy-MM-dd") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @Parameter(description = "End date (inclusive), format yyyy-MM-dd") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getStudentStats(studentId, from, to);
    }

    @GetMapping("/stats/at-risk")
    @Operation(summary = "Students exceeding the allowed absence threshold (ADMIN)", description = "Only unjustified absences (ABSENT) are counted; EXCUSED absences are excluded from the unjustified absence rate.")
    public List<StudentStatsResponse> getAtRiskStudents(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getAtRiskStudents(from, to);
    }

    @GetMapping("/stats/summary")
    @Operation(summary = "Global attendance summary (ADMIN, PROFESSOR)")
    public StatsSummaryResponse getSummary(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getSummary(from, to);
    }

    @GetMapping("/stats/by-group")
    @Operation(summary = "Attendance statistics per group (ADMIN, PROFESSOR)")
    public List<GroupStatsResponse> getGroupStats(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getGroupStats(from, to);
    }

    @GetMapping("/stats/by-subject")
    @Operation(summary = "Attendance statistics per subject (ADMIN, PROFESSOR)")
    public List<SubjectStatsResponse> getSubjectStats(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getSubjectStats(from, to);
    }

    @GetMapping("/stats/by-student")
    @Operation(summary = "Attendance statistics per student (ADMIN, PROFESSOR)")
    public List<StudentStatsResponse> getAllStudentStats(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return attendanceService.getAllStudentStats(from, to);
    }
}
