package com.campusflow.academic.service;

import com.campusflow.academic.dto.DepartmentRequest;
import com.campusflow.academic.dto.DepartmentResponse;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.mapper.AcademicMapper;
import com.campusflow.academic.repository.DepartmentRepository;
import com.campusflow.academic.repository.SchoolClassRepository;
import com.campusflow.academic.repository.SubjectRepository;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final SchoolClassRepository schoolClassRepository;
    private final SubjectRepository subjectRepository;

    @Transactional
    public DepartmentResponse create(DepartmentRequest request) {
        String code = normalizeCode(request.code());
        if (departmentRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("A department with code '" + code + "' already exists");
        }
        Department department = Department.builder()
                .code(code)
                .name(request.name().trim())
                .description(blankToNull(request.description()))
                .build();
        return AcademicMapper.toResponse(departmentRepository.save(department));
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> findAll() {
        return departmentRepository.findAll().stream().map(AcademicMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public DepartmentResponse findById(Long id) {
        return AcademicMapper.toResponse(getDepartment(id));
    }

    @Transactional
    public DepartmentResponse update(Long id, DepartmentRequest request) {
        Department department = getDepartment(id);
        String code = normalizeCode(request.code());
        if (!department.getCode().equalsIgnoreCase(code) && departmentRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("A department with code '" + code + "' already exists");
        }
        department.setCode(code);
        department.setName(request.name().trim());
        department.setDescription(blankToNull(request.description()));
        return AcademicMapper.toResponse(departmentRepository.save(department));
    }

    @Transactional
    public void delete(Long id) {
        Department department = getDepartment(id);
        if (schoolClassRepository.existsByDepartmentId(id) || subjectRepository.existsByDepartmentId(id)) {
            throw new ConflictException("Department cannot be deleted because it still contains classes or subjects");
        }
        departmentRepository.delete(department);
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
