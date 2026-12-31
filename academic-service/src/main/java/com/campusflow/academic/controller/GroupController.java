package com.campusflow.academic.controller;

import com.campusflow.academic.dto.GroupRequest;
import com.campusflow.academic.dto.GroupResponse;
import com.campusflow.academic.dto.GroupStudentsResponse;
import com.campusflow.academic.service.GroupService;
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
@RequestMapping("/api/groups")
@RequiredArgsConstructor
@Tag(name = "Groups", description = "Student group management and group members (via student-service)")
public class GroupController {

    private final GroupService groupService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a group (ADMIN)")
    public GroupResponse create(@Valid @RequestBody GroupRequest request) {
        return groupService.create(request);
    }

    @GetMapping
    @Operation(summary = "List groups, optionally filtered by class id or class name")
    public List<GroupResponse> findAll(@RequestParam(required = false) Long classId,
                                       @RequestParam(required = false) String className) {
        return groupService.findAll(classId, className);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a group by id")
    public GroupResponse findById(@PathVariable Long id) {
        return groupService.findById(id);
    }

    @GetMapping("/{id}/students")
    @Operation(summary = "List the students of a group", description = "Calls student-service through OpenFeign (GET /api/students/group/{groupId}).")
    public GroupStudentsResponse getStudents(@PathVariable Long id) {
        return groupService.getStudents(id);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a group (ADMIN)")
    public GroupResponse update(@PathVariable Long id, @Valid @RequestBody GroupRequest request) {
        return groupService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a group (ADMIN)", description = "Refused with 409 if sessions are scheduled for the group or if students are still assigned to it (checked via student-service).")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        groupService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
