package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateBillRequest(
		BigDecimal rentAmount,

		BigDecimal utilitiesAmount,

		BigDecimal electricityAmount,
		BigDecimal electricityPrevReading,
		BigDecimal electricityCurrReading,
		BigDecimal electricityRate,

		BigDecimal waterAmount,
		BigDecimal waterPrevReading,
		BigDecimal waterCurrReading,
		BigDecimal waterRate,

		BigDecimal otherChargesAmount,

		@Size(max = 500, message = "Other charges description must not exceed 500 characters.")
		String otherChargesDescription,

		@NotNull(message = "Due date is required.")
		LocalDate dueDate,

		@Size(max = 1000, message = "Notes must not exceed 1000 characters.")
		String notes
) {

	public UpdateBillRequest(
			BigDecimal rentAmount,
			BigDecimal utilitiesAmount,
			BigDecimal otherChargesAmount,
			String otherChargesDescription,
			LocalDate dueDate,
			String notes
	) {
		this(
				rentAmount, utilitiesAmount,
				null, null, null, null,
				null, null, null, null,
				otherChargesAmount, otherChargesDescription, dueDate, notes
		);
	}
}
