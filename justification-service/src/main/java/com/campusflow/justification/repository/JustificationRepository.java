package com.campusflow.justification.repository;

import com.campusflow.justification.entity.Justification;
import com.campusflow.justification.entity.JustificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JustificationRepository extends JpaRepository<Justification, Long> {

    List<Justification> findAllByOrderByCreatedAtDescIdDesc();

    List<Justification> findByStudentIdOrderByCreatedAtDescIdDesc(Long studentId);

    List<Justification> findByStatusOrderByCreatedAtDescIdDesc(JustificationStatus status);

    List<Justification> findByStudentIdAndStatusOrderByCreatedAtDescIdDesc(Long studentId, JustificationStatus status);

    boolean existsByAttendanceIdAndStatus(Long attendanceId, JustificationStatus status);
}
