package com.campusflow.academic.repository;

import com.campusflow.academic.entity.CourseSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

    List<CourseSession> findAllByOrderByDateAscStartTimeAsc();

    List<CourseSession> findByProfessorIdOrderByDateAscStartTimeAsc(Long professorId);

    List<CourseSession> findByGroupIdOrderByDateAscStartTimeAsc(Long groupId);

    List<CourseSession> findBySubjectIdOrderByDateAscStartTimeAsc(Long subjectId);

    boolean existsBySubjectId(Long subjectId);

    boolean existsByGroupId(Long groupId);

    @Query("""
            select s from CourseSession s
            where (:groupId is null or s.group.id = :groupId)
              and (:professorId is null or s.professorId = :professorId)
              and (:fromDate is null or s.date >= :fromDate)
              and (:toDate is null or s.date <= :toDate)
            order by s.date asc, s.startTime asc
            """)
    List<CourseSession> findTimetable(@Param("groupId") Long groupId,
                                      @Param("professorId") Long professorId,
                                      @Param("fromDate") LocalDate fromDate,
                                      @Param("toDate") LocalDate toDate);

    @Query("""
            select s from CourseSession s
            where s.professorId = :professorId
              and s.date = :date
              and s.startTime < :endTime
              and s.endTime > :startTime
              and (:excludeId is null or s.id <> :excludeId)
            """)
    List<CourseSession> findProfessorConflicts(@Param("professorId") Long professorId,
                                               @Param("date") LocalDate date,
                                               @Param("startTime") LocalTime startTime,
                                               @Param("endTime") LocalTime endTime,
                                               @Param("excludeId") Long excludeId);

    @Query("""
            select s from CourseSession s
            where s.group.id = :groupId
              and s.date = :date
              and s.startTime < :endTime
              and s.endTime > :startTime
              and (:excludeId is null or s.id <> :excludeId)
            """)
    List<CourseSession> findGroupConflicts(@Param("groupId") Long groupId,
                                           @Param("date") LocalDate date,
                                           @Param("startTime") LocalTime startTime,
                                           @Param("endTime") LocalTime endTime,
                                           @Param("excludeId") Long excludeId);

    @Query("""
            select s from CourseSession s
            where lower(s.room) = lower(:room)
              and s.date = :date
              and s.startTime < :endTime
              and s.endTime > :startTime
              and (:excludeId is null or s.id <> :excludeId)
            """)
    List<CourseSession> findRoomConflicts(@Param("room") String room,
                                          @Param("date") LocalDate date,
                                          @Param("startTime") LocalTime startTime,
                                          @Param("endTime") LocalTime endTime,
                                          @Param("excludeId") Long excludeId);
}
