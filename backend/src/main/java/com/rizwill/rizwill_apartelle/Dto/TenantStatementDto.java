package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

public record TenantStatementDto(
		Long tenantId,
		String tenantName,
		String contactNumber,
		TenantStatus tenantStatus,
		LocalDate moveInDate,
		LocalDate moveOutDate,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		BigDecimal roomMonthlyRate,
		List<BillDto> activeBills,
		List<BillDto> voidedBills,
		List<BillDto> bills,
		List<PaymentDto> payments,
		BigDecimal totalBilled,
		BigDecimal totalPaid,
		BigDecimal totalPaidOnVoidedBills,
		BigDecimal outstandingBalance,
		long unpaidBillCount,
		OffsetDateTime generatedAt
) {
}
