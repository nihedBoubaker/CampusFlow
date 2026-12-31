package com.campusflow.academic.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

// Client OpenFeign vers student-service : liste les étudiants d'un groupe (et vérifie qu'un groupe est vide avant suppression).
@FeignClient(name = "student-service", path = "/api")
public interface StudentClient {

    @GetMapping("/students/group/{groupId}")
    List<RemoteStudentResponse> getStudentsByGroup(@PathVariable("groupId") Long groupId);
}
