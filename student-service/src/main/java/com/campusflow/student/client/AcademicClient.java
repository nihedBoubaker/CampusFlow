package com.campusflow.student.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "academic-service", path = "/api")
public interface AcademicClient {

    @GetMapping("/groups/{id}")
    RemoteGroupResponse getGroup(@PathVariable("id") Long id);

    @GetMapping("/groups")
    List<RemoteGroupResponse> searchGroups(@RequestParam(value = "className", required = false) String className);
}
