package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotBlank;

public record SetTempPasswordRequest(
		@NotBlank(message = "Temporary password is required.")
		String temporaryPassword
) {
}
