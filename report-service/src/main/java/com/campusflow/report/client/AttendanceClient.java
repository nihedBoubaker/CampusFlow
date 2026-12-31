package com.campusflow.report.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.SpringQueryMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

// Client OpenFeign vers attendance-service : récupère synthèses, statistiques et historiques de présence.
@FeignClient(name = "attendance-service", path = "/api/attendance")
public interface AttendanceClient {

    @GetMapping("/stats/summary")
    RemoteStatsSummary getSummary(@SpringQueryMap StatsQuery query);

    @GetMapping("/stats/by-group")
    List<RemoteGroupStats> getStatsByGroup(@SpringQueryMap StatsQuery query);

    @GetMapping("/stats/by-subject")
    List<RemoteSubjectStats> getStatsBySubject(@SpringQueryMap StatsQuery query);

    @GetMapping("/stats/by-student")
    List<RemoteStudentStats> getStatsByStudent(@SpringQueryMap StatsQuery query);

    @GetMapping("/stats/at-risk")
    List<RemoteStudentStats> getAtRiskStudents(@SpringQueryMap StatsQuery query);

    @GetMapping("/student/{studentId}/stats")
    RemoteStudentStats getStudentStats(@PathVariable("studentId") Long studentId, @SpringQueryMap StatsQuery query);

    @GetMapping("/student/{studentId}")
    List<RemoteAttendanceResponse> getStudentAttendances(@PathVariable("studentId") Long studentId);
}
