package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LiftBlocklistRequest(
		@NotBlank(message = "A reason is required to lift a blocklist entry.")
		@Size(max = 500, message = "Lift reason must not exceed 500 characters.")
		String reason
) {
}
