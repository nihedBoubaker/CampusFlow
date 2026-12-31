package com.campusflow.academic.repository;

import com.campusflow.academic.entity.Subject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubjectRepository extends JpaRepository<Subject, Long> {

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByDepartmentId(Long departmentId);

    List<Subject> findByDepartmentIdOrderByCodeAsc(Long departmentId);

    List<Subject> findAllByOrderByCodeAsc();
}
