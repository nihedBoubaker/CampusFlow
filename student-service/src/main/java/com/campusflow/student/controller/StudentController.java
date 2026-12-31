package com.campusflow.student.controller;

import com.campusflow.student.dto.AssignGroupRequest;
import com.campusflow.student.dto.StudentRequest;
import com.campusflow.student.dto.StudentResponse;
import com.campusflow.student.service.StudentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
@RequestMapping("/api/students")
@RequiredArgsConstructor
@Tag(name = "Students", description = "Student management: CRUD, search and group assignment")
public class StudentController {

    private final StudentService studentService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a student (ADMIN)", description = "If a groupId is provided, its existence is verified through academic-service.")
    public StudentResponse create(@Valid @RequestBody StudentRequest request) {
        return studentService.create(request);
    }

    @GetMapping
    @Operation(summary = "List all students (ADMIN, PROFESSOR)")
    public List<StudentResponse> findAll() {
        return studentService.findAll();
    }

    @GetMapping("/search")
    @Operation(summary = "Search students by name, group or class (ADMIN, PROFESSOR)", description = "All parameters are optional and combined with AND. className is resolved to group ids through academic-service.")
    public List<StudentResponse> search(
            @Parameter(description = "Part of the first name, last name or full name") @RequestParam(required = false) String name,
            @Parameter(description = "Group identifier") @RequestParam(required = false) Long groupId,
            @Parameter(description = "Class name (resolved via academic-service)") @RequestParam(required = false) String className) {
        return studentService.search(name, groupId, className);
    }

    @GetMapping("/group/{groupId}")
    @Operation(summary = "List the students of a group (ADMIN, PROFESSOR)")
    public List<StudentResponse> findByGroup(@PathVariable Long groupId) {
        return studentService.findByGroup(groupId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a student by id (ADMIN, PROFESSOR, or the student themself)")
    public StudentResponse findById(@PathVariable Long id) {
        return studentService.findById(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a student (ADMIN)")
    public StudentResponse update(@PathVariable Long id, @Valid @RequestBody StudentRequest request) {
        return studentService.update(id, request);
    }

    @PutMapping("/{id}/group")
    @Operation(summary = "Assign a student to a group (ADMIN)", description = "The group existence is verified through academic-service.")
    public StudentResponse assignGroup(@PathVariable Long id, @Valid @RequestBody AssignGroupRequest request) {
        return studentService.assignGroup(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a student (ADMIN)")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        studentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
