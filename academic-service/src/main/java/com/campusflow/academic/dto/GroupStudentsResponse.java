package com.campusflow.academic.dto;

import com.campusflow.academic.client.RemoteStudentResponse;

import java.util.List;

public record GroupStudentsResponse(
        Long groupId,
        String groupName,
        String className,
        int studentCount,
        List<RemoteStudentResponse> students
) {
}
