package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record MoveOutPreviewResponse(
		long unpaidBillCount,
		BigDecimal unpaidBalance,
		String warning
) {
}
