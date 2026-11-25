package com.rizwill.rizwill_apartelle.Common;

import java.nio.charset.StandardCharsets;
import java.util.List;

public final class CsvUtils {

	public static final String UTF8_BOM = "\uFEFF";

	private CsvUtils() {
	}

	/**
	 * Escapes a CSV cell value and neutralizes spreadsheet formula injection
	 * by prefixing leading =, +, -, @, \t, or \r characters with a single quote (').
	 */
	public static String escapeCell(Object rawValue) {
		if (rawValue == null) {
			return "";
		}
		String str = String.valueOf(rawValue);
		if (!str.isEmpty()) {
			char first = str.charAt(0);
			if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
				str = "'" + str;
			}
		}
		boolean needsQuotes = str.indexOf(',') >= 0
				|| str.indexOf('"') >= 0
				|| str.indexOf('\n') >= 0
				|| str.indexOf('\r') >= 0;
		if (needsQuotes) {
			return "\"" + str.replace("\"", "\"\"") + "\"";
		}
		return str;
	}

	public static String row(Object... values) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < values.length; i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append(escapeCell(values[i]));
		}
		sb.append("\r\n");
		return sb.toString();
	}

	public static byte[] buildCsvBytes(List<String> headerAndRows) {
		StringBuilder sb = new StringBuilder(UTF8_BOM);
		for (String line : headerAndRows) {
			sb.append(line);
		}
		return sb.toString().getBytes(StandardCharsets.UTF_8);
	}
}
