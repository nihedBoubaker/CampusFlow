package com.campusflow.student.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteGroupResponse(Long id, String name, Long classId, String className) {
}
