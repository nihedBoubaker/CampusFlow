package com.campusflow.report.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "academic-service", path = "/api")
public interface AcademicClient {

    @GetMapping("/groups/{id}")
    RemoteGroupResponse getGroup(@PathVariable("id") Long id);

    @GetMapping("/subjects/{id}")
    RemoteSubjectResponse getSubject(@PathVariable("id") Long id);
}
