package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateBillRequest(
		@NotNull(message = "Tenant is required.")
		Long tenantId,

		@NotBlank(message = "Billing month is required (YYYY-MM).")
		String billingMonth,

		BigDecimal rentAmount,

		BigDecimal utilitiesAmount,

		BigDecimal otherChargesAmount,

		@NotNull(message = "Due date is required.")
		LocalDate dueDate
) {
}
