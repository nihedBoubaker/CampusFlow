package com.campusflow.academic.controller;

import com.campusflow.academic.client.RemoteProfessorResponse;
import com.campusflow.academic.dto.SubjectRequest;
import com.campusflow.academic.dto.SubjectResponse;
import com.campusflow.academic.service.SubjectService;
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

import java.util.List;

@RestController
@RequestMapping("/api/subjects")
@RequiredArgsConstructor
@Tag(name = "Subjects", description = "Subject management and professor assignments (via professor-service)")
public class SubjectController {

    private final SubjectService subjectService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a subject (ADMIN)")
    public SubjectResponse create(@Valid @RequestBody SubjectRequest request) {
        return subjectService.create(request);
    }

    @GetMapping
    @Operation(summary = "List subjects, optionally filtered by department")
    public List<SubjectResponse> findAll(@RequestParam(required = false) Long departmentId) {
        return subjectService.findAll(departmentId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a subject by id")
    public SubjectResponse findById(@PathVariable Long id) {
        return subjectService.findById(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a subject (ADMIN)")
    public SubjectResponse update(@PathVariable Long id, @Valid @RequestBody SubjectRequest request) {
        return subjectService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a subject (ADMIN)", description = "Refused with 409 if sessions are scheduled for the subject.")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        subjectService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/professors/{professorId}")
    @Operation(summary = "Associate a professor with a subject (ADMIN)", description = "The professor existence is verified through professor-service.")
    public SubjectResponse assignProfessor(@PathVariable Long id, @PathVariable Long professorId) {
        return subjectService.assignProfessor(id, professorId);
    }

    @DeleteMapping("/{id}/professors/{professorId}")
    @Operation(summary = "Remove a professor from a subject (ADMIN)")
    public SubjectResponse removeProfessor(@PathVariable Long id, @PathVariable Long professorId) {
        return subjectService.removeProfessor(id, professorId);
    }

    @GetMapping("/{id}/professors")
    @Operation(summary = "List the professors assigned to a subject", description = "Enriched through professor-service (GET /api/professors/{id}).")
    public List<RemoteProfessorResponse> getProfessors(@PathVariable Long id) {
        return subjectService.getProfessors(id);
    }
}
