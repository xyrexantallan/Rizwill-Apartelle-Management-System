package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record RepairHistoryEntry(
		String event,
		String timestamp,
		Long actorId,
		String actorName,
		String actorRole,
		String note,
		BigDecimal estimatedCost,
		BigDecimal actualCost,
		String priority,
		String category
) {
}
