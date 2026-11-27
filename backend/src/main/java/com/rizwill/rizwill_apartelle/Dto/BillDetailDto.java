package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;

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
		BigDecimal electricityAmount,
		BigDecimal electricityPrevReading,
		BigDecimal electricityCurrReading,
		BigDecimal electricityRate,
		BigDecimal electricityConsumption,
		BigDecimal waterAmount,
		BigDecimal waterPrevReading,
		BigDecimal waterCurrReading,
		BigDecimal waterRate,
		BigDecimal waterConsumption,
		BigDecimal otherChargesAmount,
		String otherChargesDescription,
		BigDecimal totalAmount,
		BigDecimal paidAmount,
		BigDecimal balanceAmount,
		LocalDate dueDate,
		String notes,
		BillStatus status,
		boolean overdue,
		long daysOverdue,
		long paymentCount,
		String voidReason,
		String voidPaymentHandlingNote,
		Instant voidedAt,
		Long voidedById,
		String voidedByName,
		Long createdById,
		String createdByName,
		Instant createdAt,
		Instant updatedAt,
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
				dto.electricityAmount(),
				dto.electricityPrevReading(),
				dto.electricityCurrReading(),
				dto.electricityRate(),
				dto.electricityConsumption(),
				dto.waterAmount(),
				dto.waterPrevReading(),
				dto.waterCurrReading(),
				dto.waterRate(),
				dto.waterConsumption(),
				dto.otherChargesAmount(),
				dto.otherChargesDescription(),
				dto.totalAmount(),
				dto.paidAmount(),
				dto.balanceAmount(),
				dto.dueDate(),
				dto.notes(),
				dto.status(),
				dto.overdue(),
				dto.daysOverdue(),
				dto.paymentCount(),
				dto.voidReason(),
				dto.voidPaymentHandlingNote(),
				dto.voidedAt(),
				dto.voidedById(),
				dto.voidedByName(),
				dto.createdById(),
				dto.createdByName(),
				dto.createdAt(),
				dto.updatedAt(),
				payments
		);
	}
}
