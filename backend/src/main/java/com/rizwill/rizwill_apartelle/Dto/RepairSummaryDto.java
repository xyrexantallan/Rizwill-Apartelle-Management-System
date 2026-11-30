package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

public record RepairSummaryDto(
		long pendingApprovalsCount,
		long openRequestsCount,
		BigDecimal monthlyRepairCost,
		String month,
		BigDecimal autoApproveLimit,
		long urgentPendingCount,
		BigDecimal caretakerOverrunPercent
) {
}
