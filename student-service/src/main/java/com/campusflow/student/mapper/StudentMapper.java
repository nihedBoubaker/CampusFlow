package com.campusflow.student.mapper;

import com.campusflow.student.dto.StudentResponse;
import com.campusflow.student.entity.Student;

import java.util.List;

public final class StudentMapper {

    private StudentMapper() {
    }

    public static StudentResponse toResponse(Student student) {
        return new StudentResponse(
                student.getId(),
                student.getStudentNumber(),
                student.getFirstName(),
                student.getLastName(),
                student.getEmail(),
                student.getPhone(),
                student.getDateOfBirth(),
                student.getGroupId(),
                student.getCreatedAt(),
                student.getUpdatedAt()
        );
    }

    public static List<StudentResponse> toResponseList(List<Student> students) {
        return students.stream().map(StudentMapper::toResponse).toList();
    }
}
