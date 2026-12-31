package com.campusflow.justification.dto;

public record JustificationFile(String fileName, String contentType, byte[] data) {
}
