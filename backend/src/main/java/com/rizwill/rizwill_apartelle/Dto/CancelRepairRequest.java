package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Size;

public record CancelRepairRequest(
		@Size(max = 1000, message = "Cancellation reason must be at most 1000 characters.")
		String reason
) {
}
