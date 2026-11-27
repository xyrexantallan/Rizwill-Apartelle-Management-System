package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record MonthlyIncomeSummary(
		String month,
		BigDecimal expectedIncome,
		BigDecimal collectedIncome
) {
}
