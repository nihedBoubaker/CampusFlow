package com.campusflow.report.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteSubjectStats(
        Long subjectId,
        int total,
        int present,
        int late,
        int absent,
        int excused,
        double presenceRate,
        double absenceRate,
        double justifiedAbsenceRate
) {
}
