package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Size;

public record RejectRepairRequest(
		@Size(max = 1000, message = "Rejection reason must be at most 1000 characters.")
		String reason
) {
}
