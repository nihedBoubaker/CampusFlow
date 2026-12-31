package com.campusflow.attendance.repository;

import com.campusflow.attendance.entity.Attendance;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    boolean existsByStudentIdAndSessionId(Long studentId, Long sessionId);

    List<Attendance> findAllByOrderBySessionDateDescIdDesc();

    List<Attendance> findByStudentIdOrderBySessionDateDescIdDesc(Long studentId);

    List<Attendance> findBySubjectIdOrderBySessionDateDescIdDesc(Long subjectId);

    List<Attendance> findByGroupIdOrderBySessionDateDescIdDesc(Long groupId);

    List<Attendance> findBySessionIdOrderByStudentIdAsc(Long sessionId);

    List<Attendance> findBySessionDateBetweenOrderBySessionDateDescIdDesc(LocalDate from, LocalDate to);

    List<Attendance> findBySessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(LocalDate from);

    List<Attendance> findBySessionDateLessThanEqualOrderBySessionDateDescIdDesc(LocalDate to);

    List<Attendance> findByStudentIdAndSessionDateBetweenOrderBySessionDateDescIdDesc(Long studentId, LocalDate from, LocalDate to);

    List<Attendance> findByStudentIdAndSessionDateGreaterThanEqualOrderBySessionDateDescIdDesc(Long studentId, LocalDate from);

    List<Attendance> findByStudentIdAndSessionDateLessThanEqualOrderBySessionDateDescIdDesc(Long studentId, LocalDate to);
}
