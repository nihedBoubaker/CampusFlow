package com.campusflow.report.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteStudentResponse(
        Long id,
        String studentNumber,
        String firstName,
        String lastName,
        String email,
        String phone,
        Long groupId
) {
}
