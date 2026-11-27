package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Entity.Role;

public record RecorderCollectionSummaryDto(
		Long userId,
		String fullName,
		Role role,
		BigDecimal cashTotal,
		BigDecimal gcashTotal,
		BigDecimal bankTransferTotal,
		BigDecimal activeTotal,
		long paymentCount
) {
}
