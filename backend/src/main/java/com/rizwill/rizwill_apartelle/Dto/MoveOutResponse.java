package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record MoveOutResponse(
		TenantDto tenant,
		long unpaidBillCount,
		BigDecimal unpaidBalance,
		String warning
) {
}
