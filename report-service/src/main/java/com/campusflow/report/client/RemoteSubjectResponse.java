package com.campusflow.report.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteSubjectResponse(
        Long id,
        String code,
        String name,
        String description,
        Integer credits,
        Long departmentId
) {
}
