package com.rizwill.rizwill_apartelle.Common;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class CsvUtils {

	public static final String UTF8_BOM = "\uFEFF";

	private CsvUtils() {
	}

	/**
	 * Escapes a CSV cell value and neutralizes spreadsheet formula injection
	 * by prefixing leading =, +, -, @, |, \t, \r, or \n (including after leading whitespace)
	 * with a single quote (').
	 */
	public static String escapeCell(Object rawValue) {
		if (rawValue == null) {
			return "";
		}
		String str = String.valueOf(rawValue);
		if (needsFormulaNeutralization(str)) {
			str = "'" + str;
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

	private static boolean needsFormulaNeutralization(String str) {
		if (str.isEmpty()) {
			return false;
		}
		char first = str.charAt(0);
		if (first == '\t' || first == '\r' || first == '\n' || first == '|') {
			return true;
		}
		for (int i = 0; i < str.length(); i++) {
			char c = str.charAt(i);
			if (c == '\t' || c == '\r' || c == '\n') {
				return true;
			}
			if (!Character.isWhitespace(c)) {
				return c == '=' || c == '+' || c == '-' || c == '@' || c == '|';
			}
		}
		return false;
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

	public static <T> byte[] writeCsv(Object[] header, Iterable<T> items, Function<T, Object[]> rowMapper) {
		List<String> lines = new ArrayList<>();
		lines.add(row(header));
		for (T item : items) {
			lines.add(row(rowMapper.apply(item)));
		}
		return buildCsvBytes(lines);
	}
}
