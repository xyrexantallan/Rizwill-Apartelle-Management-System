package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.BillStatus;
import com.rizwill.rizwill_apartelle.Enum.PaymentMethod;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;

public record PaymentReceiptDto(
		Long paymentId,
		String receiptNumber,
		LocalDate paymentDate,
		BigDecimal amount,
		PaymentMethod method,
		String referenceNumber,
		boolean onVoidedBill,
		Long billId,
		String billingMonth,
		BillStatus billStatus,
		BigDecimal rentAmount,
		BigDecimal utilitiesAmount,
		BigDecimal otherChargesAmount,
		BigDecimal billTotalAmount,
		BigDecimal billPaidAmount,
		BigDecimal billBalanceAmount,
		LocalDate billDueDate,
		String billVoidReason,
		Long tenantId,
		String tenantName,
		String tenantContactNumber,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		Long recordedById,
		String recordedByName,
		Role recordedByRole
) {

	public static PaymentReceiptDto from(Payment payment) {
		Bill bill = payment.getBill();
		Tenant tenant = payment.getTenant();
		Room room = bill != null ? bill.getRoom() : null;
		User recordedBy = payment.getRecordedBy();

		return new PaymentReceiptDto(
				payment.getId(),
				payment.getReceiptNumber(),
				payment.getPaymentDate(),
				payment.getAmount(),
				payment.getMethod(),
				payment.getReferenceNumber(),
				bill != null && bill.getStatus() == BillStatus.VOIDED,
				bill != null ? bill.getId() : null,
				bill != null ? bill.getBillingMonth() : null,
				bill != null ? bill.getStatus() : null,
				bill != null ? bill.getRentAmount() : null,
				bill != null ? bill.getUtilitiesAmount() : null,
				bill != null ? bill.getOtherChargesAmount() : null,
				bill != null ? bill.getTotalAmount() : null,
				bill != null ? bill.getPaidAmount() : null,
				bill != null ? bill.getBalanceAmount() : null,
				bill != null ? bill.getDueDate() : null,
				bill != null ? bill.getVoidReason() : null,
				tenant != null ? tenant.getId() : null,
				tenant != null ? tenant.getFullName() : null,
				tenant != null ? tenant.getContactNumber() : null,
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				recordedBy != null ? recordedBy.getId() : null,
				recordedBy != null ? recordedBy.getFullName() : null,
				recordedBy != null ? recordedBy.getRole() : null
		);
	}
}
