package com.campusflow.professor.service;

import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import com.campusflow.professor.client.AcademicClient;
import com.campusflow.professor.dto.AssignSubjectsRequest;
import com.campusflow.professor.dto.ProfessorRequest;
import com.campusflow.professor.dto.ProfessorResponse;
import com.campusflow.professor.entity.Professor;
import com.campusflow.professor.mapper.ProfessorMapper;
import com.campusflow.professor.repository.ProfessorRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProfessorService {

    private final ProfessorRepository professorRepository;
    private final AcademicClient academicClient;

    @Transactional
    // Unicité de l'email et du matricule ; le département est fourni par identifiant.
    public ProfessorResponse create(ProfessorRequest request) {
        String email = normalizeEmail(request.email());
        String employeeNumber = request.employeeNumber().trim().toUpperCase(Locale.ROOT);
        if (professorRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A professor with email '" + email + "' already exists");
        }
        if (professorRepository.existsByEmployeeNumberIgnoreCase(employeeNumber)) {
            throw new ConflictException("A professor with number '" + employeeNumber + "' already exists");
        }
        Professor professor = Professor.builder()
                .employeeNumber(employeeNumber)
                .firstName(request.firstName().trim())
                .lastName(request.lastName().trim())
                .email(email)
                .phone(blankToNull(request.phone()))
                .departmentId(request.departmentId())
                .subjectIds(new LinkedHashSet<>())
                .build();
        return ProfessorMapper.toResponse(professorRepository.save(professor));
    }

    @Transactional(readOnly = true)
    public List<ProfessorResponse> findAll() {
        return ProfessorMapper.toResponseList(professorRepository.findAll());
    }

    @Transactional(readOnly = true)
    public ProfessorResponse findById(Long id) {
        return ProfessorMapper.toResponse(getProfessor(id));
    }

    @Transactional(readOnly = true)
    public List<ProfessorResponse> search(String name) {
        if (name == null || name.isBlank()) {
            return findAll();
        }
        return ProfessorMapper.toResponseList(professorRepository.searchByName(name.trim()));
    }

    @Transactional(readOnly = true)
    public List<ProfessorResponse> findByDepartment(Long departmentId) {
        return ProfessorMapper.toResponseList(professorRepository.findByDepartmentIdOrderByLastNameAscFirstNameAsc(departmentId));
    }

    @Transactional(readOnly = true)
    public List<ProfessorResponse> findBySubject(Long subjectId) {
        return ProfessorMapper.toResponseList(professorRepository.findBySubjectId(subjectId));
    }

    @Transactional
    public ProfessorResponse update(Long id, ProfessorRequest request) {
        Professor professor = getProfessor(id);
        String email = normalizeEmail(request.email());
        String employeeNumber = request.employeeNumber().trim().toUpperCase(Locale.ROOT);
        if (!professor.getEmail().equalsIgnoreCase(email) && professorRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("A professor with email '" + email + "' already exists");
        }
        if (!professor.getEmployeeNumber().equalsIgnoreCase(employeeNumber) && professorRepository.existsByEmployeeNumberIgnoreCase(employeeNumber)) {
            throw new ConflictException("A professor with number '" + employeeNumber + "' already exists");
        }
        professor.setEmployeeNumber(employeeNumber);
        professor.setFirstName(request.firstName().trim());
        professor.setLastName(request.lastName().trim());
        professor.setEmail(email);
        professor.setPhone(blankToNull(request.phone()));
        professor.setDepartmentId(request.departmentId());
        return ProfessorMapper.toResponse(professorRepository.save(professor));
    }

    @Transactional
    // Vérifie chaque matière via academic-service avant de remplacer l'ensemble des matières du professeur.
    public ProfessorResponse assignSubjects(Long id, AssignSubjectsRequest request) {
        Professor professor = getProfessor(id);
        Set<Long> subjectIds = new LinkedHashSet<>(request.subjectIds());
        for (Long subjectId : subjectIds) {
            academicClient.getSubject(subjectId);
        }
        professor.setSubjectIds(subjectIds);
        return ProfessorMapper.toResponse(professorRepository.save(professor));
    }

    @Transactional
    public void delete(Long id) {
        professorRepository.delete(getProfessor(id));
    }

    private Professor getProfessor(Long id) {
        return professorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Professor not found with id " + id));
    }

    private String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
