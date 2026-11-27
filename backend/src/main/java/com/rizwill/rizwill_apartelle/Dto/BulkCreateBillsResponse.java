package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.util.List;

public record BulkCreateBillsResponse(
		String billingMonth,
		int createdCount,
		BigDecimal totalBilledAmount,
		List<BillDto> bills
) {
}
