package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Size;

public record DeletePaymentRequest(
		@Size(max = 1000, message = "Reason must not exceed 1000 characters.")
		String reason
) {
}
