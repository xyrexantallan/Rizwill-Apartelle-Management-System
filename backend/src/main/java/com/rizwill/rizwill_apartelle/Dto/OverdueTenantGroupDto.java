package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.RoomStatus;

public record OverdueTenantGroupDto(
		Long tenantId,
		String tenantName,
		String contactNumber,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		BigDecimal totalUnpaidAmount,
		long oldestDaysOverdue,
		List<BillDto> bills
) {
}
