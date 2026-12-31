package com.campusflow.academic.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Set;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteProfessorResponse(
        Long id,
        String employeeNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        Long departmentId,
        Set<Long> subjectIds
) {
}
