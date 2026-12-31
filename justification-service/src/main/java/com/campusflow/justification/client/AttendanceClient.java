package com.campusflow.justification.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

// Client OpenFeign vers attendance-service : lecture d'une présence et marquage EXCUSED lors de l'approbation.
@FeignClient(name = "attendance-service", path = "/api")
public interface AttendanceClient {

    @GetMapping("/attendance/{id}")
    RemoteAttendanceResponse getAttendance(@PathVariable("id") Long id);

    @PutMapping("/attendance/{id}/excuse")
    RemoteAttendanceResponse excuse(@PathVariable("id") Long id, @RequestBody ExcuseRequest request);
}
