package com.campusflow.professor.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ProfessorRequest(
        @NotBlank(message = "Employee number is required")
        @Size(max = 30, message = "Employee number must not exceed 30 characters")
        String employeeNumber,

        @NotBlank(message = "First name is required")
        @Size(max = 100, message = "First name must not exceed 100 characters")
        String firstName,

        @NotBlank(message = "Last name is required")
        @Size(max = 100, message = "Last name must not exceed 100 characters")
        String lastName,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be valid")
        String email,

        @Size(max = 30, message = "Phone must not exceed 30 characters")
        @Pattern(regexp = "^$|^[0-9+().\\- ]{6,30}$", message = "Phone number format is invalid")
        String phone,

        @Positive(message = "Department id must be positive")
        Long departmentId
) {
}
