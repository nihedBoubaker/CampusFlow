package com.campusflow.attendance.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "academic-service", path = "/api")
public interface AcademicClient {

    @GetMapping("/sessions/{id}")
    RemoteSessionResponse getSession(@PathVariable("id") Long id);
}
