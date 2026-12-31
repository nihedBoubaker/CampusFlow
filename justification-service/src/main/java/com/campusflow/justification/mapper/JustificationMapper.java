package com.campusflow.justification.mapper;

import com.campusflow.justification.dto.JustificationHistoryResponse;
import com.campusflow.justification.dto.JustificationResponse;
import com.campusflow.justification.entity.Justification;
import com.campusflow.justification.entity.JustificationHistory;

public final class JustificationMapper {

    private JustificationMapper() {
    }

    public static JustificationResponse toResponse(Justification justification) {
        return new JustificationResponse(
                justification.getId(),
                justification.getAttendanceId(),
                justification.getStudentId(),
                justification.getReason(),
                justification.getFileName(),
                justification.getContentType(),
                justification.getFileSize(),
                justification.getStatus(),
                justification.getReviewedBy(),
                justification.getReviewedAt(),
                justification.getRejectionReason(),
                justification.getCreatedAt(),
                justification.getUpdatedAt()
        );
    }

    public static JustificationHistoryResponse toHistoryResponse(JustificationHistory history) {
        return new JustificationHistoryResponse(
                history.getId(),
                history.getJustificationId(),
                history.getAction(),
                history.getPerformedBy(),
                history.getComment(),
                history.getCreatedAt()
        );
    }
}
