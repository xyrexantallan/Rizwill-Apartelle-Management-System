package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;

public record ReferenceCheckResponse(
		boolean valid,
		boolean duplicate,
		String code,
		String message,
		String normalizedReference,
		Long conflictingPaymentId,
		String conflictingReceiptNumber,
		String conflictingTenantName,
		LocalDate conflictingPaymentDate,
		PaymentMethod conflictingMethod
) {
}
