package com.campusflow.academic.service;

import com.campusflow.academic.dto.ClassRequest;
import com.campusflow.academic.dto.ClassResponse;
import com.campusflow.academic.entity.Department;
import com.campusflow.academic.entity.SchoolClass;
import com.campusflow.academic.mapper.AcademicMapper;
import com.campusflow.academic.repository.DepartmentRepository;
import com.campusflow.academic.repository.GroupRepository;
import com.campusflow.academic.repository.SchoolClassRepository;
import com.campusflow.common.exception.ConflictException;
import com.campusflow.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SchoolClassService {

    private final SchoolClassRepository schoolClassRepository;
    private final DepartmentRepository departmentRepository;
    private final GroupRepository groupRepository;

    @Transactional
    public ClassResponse create(ClassRequest request) {
        Department department = getDepartment(request.departmentId());
        String name = request.name().trim();
        if (schoolClassRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("A class with name '" + name + "' already exists");
        }
        SchoolClass schoolClass = SchoolClass.builder()
                .name(name)
                .level(request.level().trim())
                .department(department)
                .build();
        return AcademicMapper.toResponse(schoolClassRepository.save(schoolClass));
    }

    @Transactional(readOnly = true)
    public List<ClassResponse> findAll(Long departmentId) {
        List<SchoolClass> classes = departmentId == null
                ? schoolClassRepository.findAll()
                : schoolClassRepository.findByDepartmentIdOrderByNameAsc(departmentId);
        return classes.stream()
                .sorted(Comparator.comparing(SchoolClass::getName))
                .map(AcademicMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ClassResponse findById(Long id) {
        return AcademicMapper.toResponse(getClass(id));
    }

    @Transactional
    public ClassResponse update(Long id, ClassRequest request) {
        SchoolClass schoolClass = getClass(id);
        Department department = getDepartment(request.departmentId());
        String name = request.name().trim();
        if (!schoolClass.getName().equalsIgnoreCase(name) && schoolClassRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("A class with name '" + name + "' already exists");
        }
        schoolClass.setName(name);
        schoolClass.setLevel(request.level().trim());
        schoolClass.setDepartment(department);
        return AcademicMapper.toResponse(schoolClassRepository.save(schoolClass));
    }

    @Transactional
    public void delete(Long id) {
        SchoolClass schoolClass = getClass(id);
        if (groupRepository.existsBySchoolClassId(id)) {
            throw new ConflictException("Class cannot be deleted because it still contains groups");
        }
        schoolClassRepository.delete(schoolClass);
    }

    private SchoolClass getClass(Long id) {
        return schoolClassRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Class not found with id " + id));
    }

    private Department getDepartment(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found with id " + id));
    }
}
