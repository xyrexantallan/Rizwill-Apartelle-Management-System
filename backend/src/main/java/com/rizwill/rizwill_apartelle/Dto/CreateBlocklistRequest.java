package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateBlocklistRequest(
		@NotBlank(message = "Full name is required.")
		@Size(max = 150, message = "Full name must not exceed 150 characters.")
		String fullName,

		@Size(max = 30, message = "Contact number must not exceed 30 characters.")
		String contactNumber,

		@NotNull(message = "Reason category is required.")
		BlocklistReasonCategory reasonCategory,

		@NotBlank(message = "Reason is required.")
		@Size(max = 1000, message = "Reason must not exceed 1000 characters.")
		String reason,

		boolean permanent,

		LocalDate expiresAt
) {
}
