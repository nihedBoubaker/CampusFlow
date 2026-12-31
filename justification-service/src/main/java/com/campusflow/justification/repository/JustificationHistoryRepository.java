package com.campusflow.justification.repository;

import com.campusflow.justification.entity.JustificationHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JustificationHistoryRepository extends JpaRepository<JustificationHistory, Long> {

    List<JustificationHistory> findByJustificationIdOrderByCreatedAtAscIdAsc(Long justificationId);
}
