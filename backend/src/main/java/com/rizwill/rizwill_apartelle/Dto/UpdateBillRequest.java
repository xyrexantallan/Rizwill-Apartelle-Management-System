package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record UpdateBillRequest(
		BigDecimal rentAmount,

		BigDecimal utilitiesAmount,

		BigDecimal otherChargesAmount,

		@NotNull(message = "Due date is required.")
		LocalDate dueDate
) {
}
