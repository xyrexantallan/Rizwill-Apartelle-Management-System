package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record OverdueBillsResponse(
		BigDecimal totalUnpaidAmount,
		int overdueBillCount,
		int overdueTenantCount,
		LocalDate asOfDate,
		List<OverdueTenantGroupDto> tenants
) {
}
