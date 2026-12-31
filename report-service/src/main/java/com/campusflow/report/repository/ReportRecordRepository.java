package com.campusflow.report.repository;

import com.campusflow.report.entity.ReportRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReportRecordRepository extends JpaRepository<ReportRecord, Long> {

    List<ReportRecord> findAllByOrderByGeneratedAtDescIdDesc();
}
