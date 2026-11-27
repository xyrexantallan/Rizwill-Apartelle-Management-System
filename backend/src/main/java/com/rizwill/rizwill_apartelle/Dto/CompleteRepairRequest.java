package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CompleteRepairRequest(
		BigDecimal actualCost,
		LocalDate resolvedDate
) {
}
