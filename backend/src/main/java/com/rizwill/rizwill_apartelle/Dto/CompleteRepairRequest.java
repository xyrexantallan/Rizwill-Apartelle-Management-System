package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.Size;

public record CompleteRepairRequest(
		BigDecimal actualCost,
		LocalDate resolvedDate,
		@Size(max = 1000, message = "Remarks must not exceed 1000 characters.")
		String remarks
) {
}
