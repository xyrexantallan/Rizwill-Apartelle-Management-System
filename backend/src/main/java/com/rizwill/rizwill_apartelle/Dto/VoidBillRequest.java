package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Size;

public record VoidBillRequest(
		@Size(max = 1000, message = "Void reason must not exceed 1000 characters.")
		String reason
) {
}
