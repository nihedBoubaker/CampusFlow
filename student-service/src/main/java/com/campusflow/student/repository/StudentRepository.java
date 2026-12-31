package com.campusflow.student.repository;

import com.campusflow.student.entity.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {

    Optional<Student> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByStudentNumberIgnoreCase(String studentNumber);

    List<Student> findByGroupIdOrderByLastNameAscFirstNameAsc(Long groupId);

    List<Student> findByGroupIdInOrderByLastNameAscFirstNameAsc(Collection<Long> groupIds);

    @Query("""
            select s from Student s
            where (:name is null
                   or lower(s.firstName) like lower(concat('%', :name, '%'))
                   or lower(s.lastName) like lower(concat('%', :name, '%'))
                   or lower(concat(s.firstName, ' ', s.lastName)) like lower(concat('%', :name, '%')))
              and (:groupId is null or s.groupId = :groupId)
            order by s.lastName asc, s.firstName asc
            """)
    List<Student> search(@Param("name") String name, @Param("groupId") Long groupId);
}
