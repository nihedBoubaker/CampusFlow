package com.campusflow.academic.repository;

import com.campusflow.academic.entity.SchoolClass;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SchoolClassRepository extends JpaRepository<SchoolClass, Long> {

    boolean existsByNameIgnoreCase(String name);

    boolean existsByDepartmentId(Long departmentId);

    List<SchoolClass> findByDepartmentIdOrderByNameAsc(Long departmentId);
}
