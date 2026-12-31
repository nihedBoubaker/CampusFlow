package com.campusflow.professor.controller;

import com.campusflow.professor.dto.AssignSubjectsRequest;
import com.campusflow.professor.dto.ProfessorRequest;
import com.campusflow.professor.dto.ProfessorResponse;
import com.campusflow.professor.service.ProfessorService;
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
@RequestMapping("/api/professors")
@RequiredArgsConstructor
@Tag(name = "Professors", description = "Professor management and subject assignments")
public class ProfessorController {

    private final ProfessorService professorService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a professor (ADMIN)")
    public ProfessorResponse create(@Valid @RequestBody ProfessorRequest request) {
        return professorService.create(request);
    }

    @GetMapping
    @Operation(summary = "List all professors")
    public List<ProfessorResponse> findAll() {
        return professorService.findAll();
    }

    @GetMapping("/search")
    @Operation(summary = "Search professors by first or last name")
    public List<ProfessorResponse> search(@RequestParam(required = false) String name) {
        return professorService.search(name);
    }

    @GetMapping("/department/{departmentId}")
    @Operation(summary = "List professors of a department")
    public List<ProfessorResponse> findByDepartment(@PathVariable Long departmentId) {
        return professorService.findByDepartment(departmentId);
    }

    @GetMapping("/subject/{subjectId}")
    @Operation(summary = "List professors teaching a subject")
    public List<ProfessorResponse> findBySubject(@PathVariable Long subjectId) {
        return professorService.findBySubject(subjectId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a professor by id")
    public ProfessorResponse findById(@PathVariable Long id) {
        return professorService.findById(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a professor (ADMIN)")
    public ProfessorResponse update(@PathVariable Long id, @Valid @RequestBody ProfessorRequest request) {
        return professorService.update(id, request);
    }

    @PutMapping("/{id}/subjects")
    @Operation(summary = "Assign the subjects taught by a professor (ADMIN)", description = "Each subject id is verified through academic-service. The provided list replaces the current assignment.")
    public ProfessorResponse assignSubjects(@PathVariable Long id, @Valid @RequestBody AssignSubjectsRequest request) {
        return professorService.assignSubjects(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a professor (ADMIN)")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        professorService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
