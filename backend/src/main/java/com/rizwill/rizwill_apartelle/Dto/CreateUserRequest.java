package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
		@NotBlank(message = "Full name is required.")
		@Size(max = 150, message = "Full name must not exceed 150 characters.")
		String fullName,

		@NotBlank(message = "Email is required.")
		@Email(message = "Enter a valid email address.")
		@Size(max = 190, message = "Email must not exceed 190 characters.")
		String email,

		@NotBlank(message = "Temporary password is required.")
		String temporaryPassword
) {
}
