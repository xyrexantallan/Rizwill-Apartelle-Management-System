package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Enum.BillStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;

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
		BigDecimal otherChargesAmount,
		BigDecimal totalAmount,
		BigDecimal paidAmount,
		BigDecimal balanceAmount,
		LocalDate dueDate,
		BillStatus status,
		boolean overdue,
		long daysOverdue,
		long paymentCount,
		String voidReason
) {

	public static BillDto from(Bill bill, long paymentCount, LocalDate todayPh) {
		Tenant tenant = bill.getTenant();
		Room room = bill.getRoom();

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
				bill.getOtherChargesAmount(),
				bill.getTotalAmount(),
				bill.getPaidAmount(),
				bill.getBalanceAmount(),
				bill.getDueDate(),
				bill.getStatus(),
				isOverdue,
				overdueDays,
				paymentCount,
				bill.getVoidReason()
		);
	}
}
