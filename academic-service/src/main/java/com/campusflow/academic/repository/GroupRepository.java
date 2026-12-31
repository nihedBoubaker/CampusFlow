package com.campusflow.academic.repository;

import com.campusflow.academic.entity.Group;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface GroupRepository extends JpaRepository<Group, Long> {

    boolean existsByNameIgnoreCaseAndSchoolClassId(String name, Long classId);

    boolean existsBySchoolClassId(Long classId);

    List<Group> findBySchoolClassIdOrderByNameAsc(Long classId);

    List<Group> findBySchoolClassIdInOrderByNameAsc(Collection<Long> classIds);

    @Query("""
            select g from Group g
            where lower(g.schoolClass.name) like lower(concat('%', :className, '%'))
            order by g.name asc
            """)
    List<Group> searchByClassName(@Param("className") String className);
}
