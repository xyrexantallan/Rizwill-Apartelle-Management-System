package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record BulkCreateBillsRequest(
		@NotBlank(message = "Billing month is required (YYYY-MM).")
		String billingMonth,

		@NotNull(message = "Due date is required.")
		LocalDate dueDate,

		@NotEmpty(message = "Select at least one tenant to generate bills.")
		@Valid
		List<BulkBillItemRequest> items
) {
}
