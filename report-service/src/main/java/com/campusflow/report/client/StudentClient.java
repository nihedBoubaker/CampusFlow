package com.campusflow.report.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

// Client OpenFeign vers student-service : enrichit les rapports avec l'identité des étudiants et la composition des groupes.
@FeignClient(name = "student-service", path = "/api/students")
public interface StudentClient {

    @GetMapping("/{id}")
    RemoteStudentResponse getStudent(@PathVariable("id") Long id);

    @GetMapping("/group/{groupId}")
    List<RemoteStudentResponse> getStudentsByGroup(@PathVariable("groupId") Long groupId);
}
