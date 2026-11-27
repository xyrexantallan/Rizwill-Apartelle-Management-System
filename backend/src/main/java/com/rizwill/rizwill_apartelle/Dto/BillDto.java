package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;

public record BillDto(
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
		Instant updatedAt
) {

	public static BillDto from(Bill bill, long paymentCount, LocalDate todayPh) {
		Tenant tenant = bill.getTenant();
		Room room = bill.getRoom();
		User createdBy = bill.getCreatedBy();
		User voidedBy = bill.getVoidedBy();

		boolean isOverdue = (bill.getStatus() == BillStatus.UNPAID || bill.getStatus() == BillStatus.PARTIAL)
				&& bill.getDueDate() != null
				&& bill.getDueDate().isBefore(todayPh);
		long overdueDays = isOverdue ? ChronoUnit.DAYS.between(bill.getDueDate(), todayPh) : 0L;

		return new BillDto(
				bill.getId(),
				tenant != null ? tenant.getId() : null,
				tenant != null ? tenant.getFullName() : null,
				tenant != null ? tenant.getContactNumber() : null,
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				bill.getBillingMonth(),
				bill.getRentAmount(),
				bill.getUtilitiesAmount(),
				bill.getElectricityAmount(),
				bill.getElectricityPrevReading(),
				bill.getElectricityCurrReading(),
				bill.getElectricityRate(),
				bill.getElectricityConsumption(),
				bill.getWaterAmount(),
				bill.getWaterPrevReading(),
				bill.getWaterCurrReading(),
				bill.getWaterRate(),
				bill.getWaterConsumption(),
				bill.getOtherChargesAmount(),
				bill.getOtherChargesDescription(),
				bill.getTotalAmount(),
				bill.getPaidAmount(),
				bill.getBalanceAmount(),
				bill.getDueDate(),
				bill.getNotes(),
				bill.getStatus(),
				isOverdue,
				overdueDays,
				paymentCount,
				bill.getVoidReason(),
				bill.getVoidPaymentHandlingNote(),
				bill.getVoidedAt(),
				voidedBy != null ? voidedBy.getId() : null,
				voidedBy != null ? voidedBy.getFullName() : null,
				createdBy != null ? createdBy.getId() : null,
				createdBy != null ? createdBy.getFullName() : null,
				bill.getCreatedAt(),
				bill.getUpdatedAt()
		);
	}
}
