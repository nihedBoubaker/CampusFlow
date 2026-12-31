package com.campusflow.attendance.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// Client OpenFeign vers student-service : vérifie l'existence de l'étudiant et récupère son groupe.
@FeignClient(name = "student-service", path = "/api")
public interface StudentClient {

    @GetMapping("/students/{id}")
    RemoteStudentResponse getStudent(@PathVariable("id") Long id);
}
