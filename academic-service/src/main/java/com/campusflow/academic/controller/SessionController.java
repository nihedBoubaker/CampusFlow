package com.campusflow.academic.controller;

import com.campusflow.academic.dto.SessionRequest;
import com.campusflow.academic.dto.SessionResponse;
import com.campusflow.academic.dto.TimetableResponse;
import com.campusflow.academic.service.SessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
@Tag(name = "Course Sessions", description = "Course session scheduling with automatic conflict detection (professor, group and room overlaps)")
public class SessionController {

    private final SessionService sessionService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Schedule a course session (ADMIN)", description = "Checks that the professor exists and teaches the subject (professor-service), that endTime is after startTime, and that no professor/group/room overlap exists. Returns 409 on conflict.")
    public SessionResponse create(@Valid @RequestBody SessionRequest request) {
        return sessionService.create(request);
    }

    @GetMapping
    @Operation(summary = "List sessions, optionally filtered by professor, group or subject")
    public List<SessionResponse> findAll(@RequestParam(required = false) Long professorId,
                                         @RequestParam(required = false) Long groupId,
                                         @RequestParam(required = false) Long subjectId) {
        return sessionService.findAll(professorId, groupId, subjectId);
    }

    @GetMapping("/timetable")
    @Operation(summary = "Get a timetable (emploi du temps) grouped by day",
            description = "Returns the sessions of a group and/or a professor between two inclusive dates (both optional), grouped by day in chronological order. At least one of groupId or professorId is required; a malformed request returns 400 and an unknown group returns 404.")
    public TimetableResponse timetable(@RequestParam(required = false) Long groupId,
                                       @RequestParam(required = false) Long professorId,
                                       @RequestParam(required = false) LocalDate from,
                                       @RequestParam(required = false) LocalDate to) {
        return sessionService.timetable(groupId, professorId, from, to);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a session by id")
    public SessionResponse findById(@PathVariable Long id) {
        return sessionService.findById(id);
    }

    @GetMapping("/professor/{professorId}")
    @Operation(summary = "List the sessions of a professor")
    public List<SessionResponse> findByProfessor(@PathVariable Long professorId) {
        return sessionService.findByProfessor(professorId);
    }

    @GetMapping("/group/{groupId}")
    @Operation(summary = "List the sessions of a group")
    public List<SessionResponse> findByGroup(@PathVariable Long groupId) {
        return sessionService.findByGroup(groupId);
    }

    @GetMapping("/subject/{subjectId}")
    @Operation(summary = "List the sessions of a subject")
    public List<SessionResponse> findBySubject(@PathVariable Long subjectId) {
        return sessionService.findBySubject(subjectId);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a course session (ADMIN)", description = "Re-runs all validations and conflict detection, excluding the session itself.")
    public SessionResponse update(@PathVariable Long id, @Valid @RequestBody SessionRequest request) {
        return sessionService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a course session (ADMIN)")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        sessionService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
