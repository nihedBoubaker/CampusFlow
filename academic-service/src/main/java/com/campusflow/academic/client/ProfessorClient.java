package com.campusflow.academic.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// Client OpenFeign vers professor-service : vérifie que le professeur existe et enseigne la matière.
@FeignClient(name = "professor-service", path = "/api")
public interface ProfessorClient {

    @GetMapping("/professors/{id}")
    RemoteProfessorResponse getProfessor(@PathVariable("id") Long id);
}
