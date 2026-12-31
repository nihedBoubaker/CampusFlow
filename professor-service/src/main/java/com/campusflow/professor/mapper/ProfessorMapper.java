package com.campusflow.professor.mapper;

import com.campusflow.professor.dto.ProfessorResponse;
import com.campusflow.professor.entity.Professor;

import java.util.LinkedHashSet;
import java.util.List;

public final class ProfessorMapper {

    private ProfessorMapper() {
    }

    public static ProfessorResponse toResponse(Professor professor) {
        return new ProfessorResponse(
                professor.getId(),
                professor.getEmployeeNumber(),
                professor.getFirstName(),
                professor.getLastName(),
                professor.getEmail(),
                professor.getPhone(),
                professor.getDepartmentId(),
                new LinkedHashSet<>(professor.getSubjectIds()),
                professor.getCreatedAt(),
                professor.getUpdatedAt()
        );
    }

    public static List<ProfessorResponse> toResponseList(List<Professor> professors) {
        return professors.stream().map(ProfessorMapper::toResponse).toList();
    }
}
