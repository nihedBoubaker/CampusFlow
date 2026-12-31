package com.campusflow.professor.repository;

import com.campusflow.professor.entity.Professor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProfessorRepository extends JpaRepository<Professor, Long> {

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmployeeNumberIgnoreCase(String employeeNumber);

    List<Professor> findByDepartmentIdOrderByLastNameAscFirstNameAsc(Long departmentId);

    @Query("""
            select p from Professor p
            where lower(p.firstName) like lower(concat('%', :name, '%'))
               or lower(p.lastName) like lower(concat('%', :name, '%'))
               or lower(concat(p.firstName, ' ', p.lastName)) like lower(concat('%', :name, '%'))
            order by p.lastName asc, p.firstName asc
            """)
    List<Professor> searchByName(@Param("name") String name);

    @Query("select p from Professor p join p.subjectIds subjectId where subjectId = :subjectId order by p.lastName asc")
    List<Professor> findBySubjectId(@Param("subjectId") Long subjectId);
}
