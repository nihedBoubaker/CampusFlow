package com.campusflow.attendance.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record ExcuseRequest(
        @Schema(description = "Identifier of the approved justification linked to this absence", example = "1")
        Long justificationId
) {
}
