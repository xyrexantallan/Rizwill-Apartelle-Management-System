package com.rizwill.rizwill_apartelle.Common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class MoneyUtils {

	private static final DecimalFormatSymbols PH_SYMBOLS = DecimalFormatSymbols.getInstance(Locale.US);

	private MoneyUtils() {
	}

	public static BigDecimal scale(BigDecimal amount) {
		if (amount == null) {
			return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
		}
		return amount.setScale(2, RoundingMode.HALF_UP);
	}

	public static String formatPeso(BigDecimal amount) {
		BigDecimal scaled = scale(amount);
		DecimalFormat df = new DecimalFormat("#,##0.00", PH_SYMBOLS);
		if (scaled.signum() < 0) {
			return "-₱" + df.format(scaled.abs());
		}
		return "₱" + df.format(scaled);
	}

	public static boolean isPositive(BigDecimal amount) {
		return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
	}
}
