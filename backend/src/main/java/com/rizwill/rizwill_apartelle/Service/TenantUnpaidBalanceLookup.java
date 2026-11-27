package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

public interface TenantUnpaidBalanceLookup {

	record UnpaidBalanceSummary(long unpaidBillCount, BigDecimal unpaidBalance) {

		public static final UnpaidBalanceSummary ZERO =
				new UnpaidBalanceSummary(0L, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
	}

	UnpaidBalanceSummary getUnpaidSummary(Long tenantId);
}
