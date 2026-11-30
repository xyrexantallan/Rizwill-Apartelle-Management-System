package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Entity.RoomStatus;

public record BulkBillPreviewItemDto(
		Long tenantId,
		String tenantName,
		String contactNumber,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		BigDecimal roomMonthlyRate,
		long activeTenantCount,
		boolean eligible,
		String skipReason,
		BigDecimal suggestedRent,
		String formula,
		BigDecimal lastElectricityReading,
		BigDecimal lastWaterReading
) {
}
