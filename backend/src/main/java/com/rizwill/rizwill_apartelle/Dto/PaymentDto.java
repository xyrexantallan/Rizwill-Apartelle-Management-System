package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;

public record PaymentDto(
		Long id,
		String receiptNumber,
		Long billId,
		String billingMonth,
		BillStatus billStatus,
		BigDecimal billTotalAmount,
		BigDecimal billBalance,
		boolean onVoidedBill,
		Long tenantId,
		String tenantName,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		BigDecimal amount,
		PaymentMethod method,
		String referenceNumber,
		LocalDate paymentDate,
		String notes,
		Long recordedById,
		String recordedByName,
		Instant createdAt,
		Instant updatedAt
) {

	public static PaymentDto from(Payment payment) {
		Bill bill = payment.getBill();
		Tenant tenant = payment.getTenant();
		Room room = bill != null ? bill.getRoom() : null;
		User recordedBy = payment.getRecordedBy();

		return new PaymentDto(
				payment.getId(),
				payment.getReceiptNumber(),
				bill != null ? bill.getId() : null,
				bill != null ? bill.getBillingMonth() : null,
				bill != null ? bill.getStatus() : null,
				bill != null ? bill.getTotalAmount() : null,
				bill != null ? bill.getBalanceAmount() : null,
				bill != null && bill.getStatus() == BillStatus.VOIDED,
				tenant != null ? tenant.getId() : null,
				tenant != null ? tenant.getFullName() : null,
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				payment.getAmount(),
				payment.getMethod(),
				payment.getReferenceNumber(),
				payment.getPaymentDate(),
				payment.getNotes(),
				recordedBy != null ? recordedBy.getId() : null,
				recordedBy != null ? recordedBy.getFullName() : null,
				payment.getCreatedAt(),
				payment.getUpdatedAt()
		);
	}
}
