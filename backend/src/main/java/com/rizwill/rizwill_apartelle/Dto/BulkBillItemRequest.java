package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BulkBillItemRequest(
		@NotNull(message = "Tenant is required.")
		Long tenantId,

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

		@Size(max = 1000, message = "Notes must not exceed 1000 characters.")
		String notes
) {
}
