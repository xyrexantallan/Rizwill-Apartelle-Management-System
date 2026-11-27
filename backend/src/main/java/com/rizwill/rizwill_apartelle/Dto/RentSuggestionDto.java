package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Entity.RoomStatus;

public record RentSuggestionDto(
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		BigDecimal roomMonthlyRate,
		long activeTenantCount,
		BigDecimal suggestedRent,
		String formula
) {
}
