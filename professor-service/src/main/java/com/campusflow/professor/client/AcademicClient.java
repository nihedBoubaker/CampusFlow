package com.campusflow.professor.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// Client OpenFeign vers academic-service : vérifie l'existence d'une matière lors de l'affectation.
@FeignClient(name = "academic-service", path = "/api")
public interface AcademicClient {

    @GetMapping("/subjects/{id}")
    RemoteSubjectResponse getSubject(@PathVariable("id") Long id);
}
