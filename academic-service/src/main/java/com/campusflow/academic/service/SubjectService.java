package com.campusflow.academic.service;

import com.campusflow.academic.client.ProfessorClient;
import com.campusflow.academic.client.RemoteProfessorResponse;
import com.campusflow.academic.dto.SubjectRequest;
import com.campusflow.academic.dto.SubjectResponse;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.Subject;
import com.campusflow.academic.mapper.AcademicMapper;
import com.campusflow.academic.repository.CourseSessionRepository;
import com.campusflow.academic.repository.DepartmentRepository;
import com.campusflow.academic.repository.SubjectRepository;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class SubjectService {

    private final SubjectRepository subjectRepository;
    private final DepartmentRepository departmentRepository;
    private final CourseSessionRepository courseSessionRepository;
    private final ProfessorClient professorClient;

    @Transactional
    public SubjectResponse create(SubjectRequest request) {
        Department department = getDepartment(request.departmentId());
        String code = normalizeCode(request.code());
        if (subjectRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("A subject with code '" + code + "' already exists");
        }
        Subject subject = Subject.builder()
                .code(code)
                .name(request.name().trim())
                .description(blankToNull(request.description()))
                .credits(request.credits())
                .department(department)
                .professorIds(new LinkedHashSet<>())
                .build();
        return AcademicMapper.toResponse(subjectRepository.save(subject));
    }

    @Transactional(readOnly = true)
    public List<SubjectResponse> findAll(Long departmentId) {
        List<Subject> subjects = departmentId == null
                ? subjectRepository.findAllByOrderByCodeAsc()
                : subjectRepository.findByDepartmentIdOrderByCodeAsc(departmentId);
        return subjects.stream().map(AcademicMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SubjectResponse findById(Long id) {
        return AcademicMapper.toResponse(getSubject(id));
    }

    @Transactional
    public SubjectResponse update(Long id, SubjectRequest request) {
        Subject subject = getSubject(id);
        Department department = getDepartment(request.departmentId());
        String code = normalizeCode(request.code());
        if (!subject.getCode().equalsIgnoreCase(code) && subjectRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("A subject with code '" + code + "' already exists");
        }
        subject.setCode(code);
        subject.setName(request.name().trim());
        subject.setDescription(blankToNull(request.description()));
        subject.setCredits(request.credits());
        subject.setDepartment(department);
        return AcademicMapper.toResponse(subjectRepository.save(subject));
    }

    @Transactional
    public void delete(Long id) {
        Subject subject = getSubject(id);
        if (courseSessionRepository.existsBySubjectId(id)) {
            throw new ConflictException("Subject cannot be deleted because course sessions are scheduled for it");
        }
        subjectRepository.delete(subject);
    }

    @Transactional
    public SubjectResponse assignProfessor(Long subjectId, Long professorId) {
        Subject subject = getSubject(subjectId);
        RemoteProfessorResponse professor = professorClient.getProfessor(professorId);
        if (professor == null || professor.id() == null) {
            throw new ResourceNotFoundException("Professor not found with id " + professorId);
        }
        if (subject.getProfessorIds().contains(professorId)) {
            throw new ConflictException("Professor with id " + professorId + " is already assigned to subject " + subject.getCode());
        }
        subject.getProfessorIds().add(professorId);
        return AcademicMapper.toResponse(subjectRepository.save(subject));
    }

    @Transactional
    public SubjectResponse removeProfessor(Long subjectId, Long professorId) {
        Subject subject = getSubject(subjectId);
        if (!subject.getProfessorIds().contains(professorId)) {
            throw new ResourceNotFoundException("Professor with id " + professorId + " is not assigned to subject " + subject.getCode());
        }
        subject.getProfessorIds().remove(professorId);
        return AcademicMapper.toResponse(subjectRepository.save(subject));
    }

    @Transactional(readOnly = true)
    public List<RemoteProfessorResponse> getProfessors(Long subjectId) {
        Subject subject = getSubject(subjectId);
        return subject.getProfessorIds().stream()
                .map(professorClient::getProfessor)
                .toList();
    }

    private Subject getSubject(Long id) {
        return subjectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Subject not found with id " + id));
    }

    private Department getDepartment(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found with id " + id));
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
