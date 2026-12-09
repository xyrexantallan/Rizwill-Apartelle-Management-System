package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTenantRequest(
		@NotBlank(message = "Full name is required.")
		@Size(max = 150, message = "Full name must not exceed 150 characters.")
		String fullName,

		@NotBlank(message = "Contact number is required.")
		@Size(max = 30, message = "Contact number is too long.")
		String contactNumber,

		@NotNull(message = "Move-in date is required.")
		LocalDate moveInDate,

		Long roomId
) {
}
