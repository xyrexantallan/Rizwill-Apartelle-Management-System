package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record BulkBillPreviewDto(
		String billingMonth,
		LocalDate defaultDueDate,
		int eligibleCount,
		int skippedCount,
		BigDecimal defaultElectricityRate,
		BigDecimal defaultWaterRate,
		List<BulkBillPreviewItemDto> items
) {
}
