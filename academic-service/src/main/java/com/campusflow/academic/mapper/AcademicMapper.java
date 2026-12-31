package com.campusflow.academic.mapper;

import com.campusflow.academic.dto.ClassResponse;
import com.campusflow.academic.dto.DepartmentResponse;
import com.campusflow.academic.dto.GroupResponse;
import com.campusflow.academic.dto.SessionResponse;
import com.campusflow.academic.dto.SubjectResponse;
import com.campusflow.academic.entity.CourseSession;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.Group;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.entity.Subject;

import java.util.LinkedHashSet;

public final class AcademicMapper {

    private AcademicMapper() {
    }

    public static DepartmentResponse toResponse(Department department) {
        return new DepartmentResponse(department.getId(), department.getCode(), department.getName(),
                department.getDescription(), department.getCreatedAt(), department.getUpdatedAt());
    }

    public static ClassResponse toResponse(SchoolClass schoolClass) {
        return new ClassResponse(schoolClass.getId(), schoolClass.getName(), schoolClass.getLevel(),
                schoolClass.getDepartment().getId(), schoolClass.getDepartment().getName(),
                schoolClass.getCreatedAt(), schoolClass.getUpdatedAt());
    }

    public static GroupResponse toResponse(Group group) {
        SchoolClass schoolClass = group.getSchoolClass();
        return new GroupResponse(group.getId(), group.getName(), group.getCapacity(),
                schoolClass.getId(), schoolClass.getName(), schoolClass.getLevel(),
                schoolClass.getDepartment().getId(), group.getCreatedAt(), group.getUpdatedAt());
    }

    public static SubjectResponse toResponse(Subject subject) {
        return new SubjectResponse(subject.getId(), subject.getCode(), subject.getName(), subject.getDescription(),
                subject.getCredits(), subject.getDepartment().getId(), subject.getDepartment().getName(),
                new LinkedHashSet<>(subject.getProfessorIds()), subject.getCreatedAt(), subject.getUpdatedAt());
    }

    public static SessionResponse toResponse(CourseSession session) {
        return new SessionResponse(session.getId(), session.getTitle(),
                session.getSubject().getId(), session.getSubject().getCode(), session.getSubject().getName(),
                session.getGroup().getId(), session.getGroup().getName(),
                session.getProfessorId(), session.getRoom(), session.getDate(),
                session.getStartTime(), session.getEndTime(), session.getCreatedAt(), session.getUpdatedAt());
    }
}
