package com.campusflow.attendance.mapper;

import com.campusflow.attendance.dto.AttendanceResponse;
import com.campusflow.attendance.entity.Attendance;

public final class AttendanceMapper {

    private AttendanceMapper() {
    }

    public static AttendanceResponse toResponse(Attendance attendance) {
        return new AttendanceResponse(
                attendance.getId(),
                attendance.getStudentId(),
                attendance.getSessionId(),
                attendance.getSubjectId(),
                attendance.getGroupId(),
                attendance.getSessionDate(),
                attendance.getStatus(),
                attendance.getNote(),
                attendance.getRecordedBy(),
                attendance.getJustificationId(),
                attendance.getCreatedAt(),
                attendance.getUpdatedAt()
        );
    }
}
