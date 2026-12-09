package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.rizwill.rizwill_apartelle.Enum.BillStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;

public record BillDetailDto(
		Long id,
		Long tenantId,
		String tenantName,
		String tenantContactNumber,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		String billingMonth,
		BigDecimal rentAmount,
		BigDecimal utilitiesAmount,
		BigDecimal otherChargesAmount,
		BigDecimal totalAmount,
		BigDecimal paidAmount,
		BigDecimal balanceAmount,
		LocalDate dueDate,
		BillStatus status,
		boolean overdue,
		long daysOverdue,
		long paymentCount,
		String voidReason,
		List<PaymentDto> payments
) {

	public static BillDetailDto from(BillDto dto, List<PaymentDto> payments) {
		return new BillDetailDto(
				dto.id(),
				dto.tenantId(),
				dto.tenantName(),
				dto.tenantContactNumber(),
				dto.roomId(),
				dto.roomNumber(),
				dto.roomStatus(),
				dto.billingMonth(),
				dto.rentAmount(),
				dto.utilitiesAmount(),
				dto.otherChargesAmount(),
				dto.totalAmount(),
				dto.paidAmount(),
				dto.balanceAmount(),
				dto.dueDate(),
				dto.status(),
				dto.overdue(),
				dto.daysOverdue(),
				dto.paymentCount(),
				dto.voidReason(),
				payments
		);
	}
}
