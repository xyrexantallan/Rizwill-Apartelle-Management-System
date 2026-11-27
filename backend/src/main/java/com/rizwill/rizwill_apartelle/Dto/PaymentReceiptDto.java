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
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;

public record PaymentReceiptDto(
		Long paymentId,
		String receiptNumber,
		LocalDate paymentDate,
		BigDecimal amount,
		PaymentMethod method,
		String referenceNumber,
		String notes,
		boolean onVoidedBill,
		Long billId,
		String billingMonth,
		BillStatus billStatus,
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
		BigDecimal billTotalAmount,
		BigDecimal billPaidAmount,
		BigDecimal billBalanceAmount,
		LocalDate billDueDate,
		String billVoidReason,
		String billVoidPaymentHandlingNote,
		Long tenantId,
		String tenantName,
		String tenantContactNumber,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		Long recordedById,
		String recordedByName,
		Role recordedByRole,
		Instant recordedAt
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
				payment.getNotes(),
				bill != null && bill.getStatus() == BillStatus.VOIDED,
				bill != null ? bill.getId() : null,
				bill != null ? bill.getBillingMonth() : null,
				bill != null ? bill.getStatus() : null,
				bill != null ? bill.getRentAmount() : null,
				bill != null ? bill.getUtilitiesAmount() : null,
				bill != null ? bill.getElectricityAmount() : null,
				bill != null ? bill.getElectricityPrevReading() : null,
				bill != null ? bill.getElectricityCurrReading() : null,
				bill != null ? bill.getElectricityRate() : null,
				bill != null ? bill.getElectricityConsumption() : null,
				bill != null ? bill.getWaterAmount() : null,
				bill != null ? bill.getWaterPrevReading() : null,
				bill != null ? bill.getWaterCurrReading() : null,
				bill != null ? bill.getWaterRate() : null,
				bill != null ? bill.getWaterConsumption() : null,
				bill != null ? bill.getOtherChargesAmount() : null,
				bill != null ? bill.getOtherChargesDescription() : null,
				bill != null ? bill.getTotalAmount() : null,
				bill != null ? bill.getPaidAmount() : null,
				bill != null ? bill.getBalanceAmount() : null,
				bill != null ? bill.getDueDate() : null,
				bill != null ? bill.getVoidReason() : null,
				bill != null ? bill.getVoidPaymentHandlingNote() : null,
				tenant != null ? tenant.getId() : null,
				tenant != null ? tenant.getFullName() : null,
				tenant != null ? tenant.getContactNumber() : null,
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				recordedBy != null ? recordedBy.getId() : null,
				recordedBy != null ? recordedBy.getFullName() : null,
				recordedBy != null ? recordedBy.getRole() : null,
				payment.getCreatedAt()
		);
	}
}
