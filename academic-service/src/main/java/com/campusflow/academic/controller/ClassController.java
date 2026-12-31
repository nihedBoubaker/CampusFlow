package com.campusflow.academic.controller;

import com.campusflow.academic.dto.ClassRequest;
import com.campusflow.academic.dto.ClassResponse;
import com.campusflow.academic.service.SchoolClassService;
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
@RequestMapping("/api/classes")
@RequiredArgsConstructor
@Tag(name = "Classes", description = "Class (promotion) management")
public class ClassController {

    private final SchoolClassService schoolClassService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a class (ADMIN)")
    public ClassResponse create(@Valid @RequestBody ClassRequest request) {
        return schoolClassService.create(request);
    }

    @GetMapping
    @Operation(summary = "List classes, optionally filtered by department")
    public List<ClassResponse> findAll(@RequestParam(required = false) Long departmentId) {
        return schoolClassService.findAll(departmentId);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a class by id")
    public ClassResponse findById(@PathVariable Long id) {
        return schoolClassService.findById(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a class (ADMIN)")
    public ClassResponse update(@PathVariable Long id, @Valid @RequestBody ClassRequest request) {
        return schoolClassService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a class (ADMIN)", description = "Refused with 409 if the class still contains groups.")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        schoolClassService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
