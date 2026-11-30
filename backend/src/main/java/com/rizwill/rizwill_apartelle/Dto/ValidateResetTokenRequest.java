package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotBlank;

public record ValidateResetTokenRequest(
		@NotBlank(message = "Reset token is required.")
		String token
) {
}
