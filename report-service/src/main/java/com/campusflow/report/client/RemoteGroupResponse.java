package com.campusflow.report.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteGroupResponse(
        Long id,
        String name,
        Integer capacity,
        Long classId,
        String className,
        String classLevel,
        Long departmentId
) {
}
