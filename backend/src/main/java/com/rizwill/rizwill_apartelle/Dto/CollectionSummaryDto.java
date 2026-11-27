package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CollectionSummaryDto(
		LocalDate dateFrom,
		LocalDate dateTo,
		Long recordedById,
		BigDecimal cashTotal,
		BigDecimal gcashTotal,
		BigDecimal bankTransferTotal,
		BigDecimal activeTotal,
		long paymentCount,
		BigDecimal voidedBillPaymentsTotal,
		long voidedBillPaymentCount,
		List<RecorderCollectionSummaryDto> byRecorder
) {
}
