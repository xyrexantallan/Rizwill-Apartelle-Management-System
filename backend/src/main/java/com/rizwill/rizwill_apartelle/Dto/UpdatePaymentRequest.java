package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdatePaymentRequest(
		@NotNull(message = "Payment amount is required.")
		BigDecimal amount,

		@NotNull(message = "Payment method is required.")
		PaymentMethod method,

		@Size(max = 120, message = "Reference number must not exceed 120 characters.")
		String referenceNumber,

		@NotNull(message = "Payment date is required.")
		LocalDate paymentDate,

		@Size(max = 1000, message = "Notes must not exceed 1000 characters.")
		String notes,

		@Size(max = 1000, message = "Reason must not exceed 1000 characters.")
		String reason
) {
}
