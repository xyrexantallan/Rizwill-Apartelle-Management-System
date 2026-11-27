package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record TenantUnpaidSummary(
		long unpaidBillCount,
		BigDecimal unpaidBalance
) {
}
