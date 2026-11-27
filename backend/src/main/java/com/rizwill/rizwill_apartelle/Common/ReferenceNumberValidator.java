package com.rizwill.rizwill_apartelle.Common;

import java.util.Locale;
import java.util.regex.Pattern;

import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;

public final class ReferenceNumberValidator {

	private static final int MAX_RAW_LENGTH = 120;
	private static final Pattern STRIP_SEPARATORS = Pattern.compile("[\\s\\-]+");
	private static final Pattern GCASH_INPUT_CHARS = Pattern.compile("^[0-9\\s\\-]+$");
	private static final Pattern GCASH_NORMALIZED = Pattern.compile("^\\d{9,13}$");
	private static final Pattern BANK_INPUT_CHARS = Pattern.compile("^[A-Za-z0-9\\s\\-]+$");
	private static final Pattern BANK_NORMALIZED = Pattern.compile("^[A-Z0-9]{6,30}$");
	private static final Pattern HAS_DIGIT = Pattern.compile(".*\\d.*");

	private ReferenceNumberValidator() {
	}

	public static String normalize(String raw) {
		if (raw == null) {
			return null;
		}
		String stripped = STRIP_SEPARATORS.matcher(raw).replaceAll("").toUpperCase(Locale.ROOT);
		return stripped.isEmpty() ? null : stripped;
	}

	public static boolean isObviouslyFake(String normalized) {
		if (normalized == null || normalized.isEmpty()) {
			return true;
		}
		if (allSameChar(normalized)) {
			return true;
		}
		if (hasConsecutiveRun(normalized, 6)) {
			return true;
		}
		if (isRepeatedPattern(normalized, 2) || isRepeatedPattern(normalized, 3)) {
			return true;
		}
		if (hasSequentialRun(normalized, 6)) {
			return true;
		}
		return false;
	}

	public static ValidationResult validate(PaymentMethod method, String raw) {
		if (method == PaymentMethod.CASH) {
			return new ValidationResult(true, null, null, null, null);
		}

		String methodLabel = method == PaymentMethod.GCASH ? "GCash" : "Bank Transfer";
		String trimmed = raw == null ? null : raw.trim();
		if (trimmed == null || trimmed.isEmpty()) {
			return new ValidationResult(
					false,
					"REFERENCE_NUMBER_REQUIRED",
					"Reference number is required for " + methodLabel + " payments.",
					null,
					null
			);
		}

		if (trimmed.length() > MAX_RAW_LENGTH) {
			return new ValidationResult(
					false,
					"REFERENCE_NUMBER_TOO_LONG",
					"Reference number must not exceed " + MAX_RAW_LENGTH + " characters.",
					trimmed,
					normalize(trimmed)
			);
		}

		String display = NameNormalizer.normalizeWhitespace(trimmed);
		String normalized = normalize(trimmed);

		if (method == PaymentMethod.GCASH) {
			if (!GCASH_INPUT_CHARS.matcher(trimmed).matches()) {
				return new ValidationResult(
						false,
						"INVALID_GCASH_REFERENCE",
						"GCash reference number must contain digits only (9 to 13 digits, e.g., 1028 4931 0742 5).",
						display,
						normalized
				);
			}
			if (normalized == null || !GCASH_NORMALIZED.matcher(normalized).matches()) {
				return new ValidationResult(
						false,
						"INVALID_GCASH_REFERENCE",
						"GCash reference number must be 9 to 13 digits.",
						display,
						normalized
				);
			}
			if (isObviouslyFake(normalized)) {
				return new ValidationResult(
						false,
						"FAKE_REFERENCE_NUMBER",
						"GCash reference number looks like a placeholder or sequential number. Enter the real reference from the receipt.",
						display,
						normalized
				);
			}
			return new ValidationResult(true, null, null, display, normalized);
		}

		// BANK_TRANSFER
		if (!BANK_INPUT_CHARS.matcher(trimmed).matches()) {
			return new ValidationResult(
					false,
					"INVALID_BANK_REFERENCE",
					"Bank transfer reference number may only contain letters, digits, spaces, and hyphens.",
					display,
					normalized
			);
		}
		if (normalized == null
				|| !BANK_NORMALIZED.matcher(normalized).matches()
				|| !HAS_DIGIT.matcher(normalized).matches()) {
			return new ValidationResult(
					false,
					"INVALID_BANK_REFERENCE",
					"Bank transfer reference number must be 6 to 30 letters and digits and include at least one digit.",
					display,
					normalized
			);
		}
		if (isObviouslyFake(normalized)) {
			return new ValidationResult(
					false,
					"FAKE_REFERENCE_NUMBER",
					"Bank transfer reference number looks like a placeholder or repeated pattern. Enter the real reference from the transfer slip.",
					display,
					normalized
			);
		}
		return new ValidationResult(true, null, null, display, normalized);
	}

	private static boolean allSameChar(String s) {
		char first = s.charAt(0);
		for (int i = 1; i < s.length(); i++) {
			if (s.charAt(i) != first) {
				return false;
			}
		}
		return true;
	}

	private static boolean hasConsecutiveRun(String s, int minLen) {
		int run = 1;
		for (int i = 1; i < s.length(); i++) {
			if (s.charAt(i) == s.charAt(i - 1)) {
				run++;
				if (run >= minLen) {
					return true;
				}
			} else {
				run = 1;
			}
		}
		return false;
	}

	private static boolean isRepeatedPattern(String s, int period) {
		if (s.length() < period * 2) {
			return false;
		}
		for (int i = period; i < s.length(); i++) {
			if (s.charAt(i) != s.charAt(i % period)) {
				return false;
			}
		}
		return true;
	}

	private static boolean hasSequentialRun(String s, int minLen) {
		int asc = 1;
		int desc = 1;
		for (int i = 1; i < s.length(); i++) {
			char prev = s.charAt(i - 1);
			char curr = s.charAt(i);
			boolean sameCategory = (Character.isDigit(prev) && Character.isDigit(curr))
					|| (Character.isLetter(prev) && Character.isLetter(curr));
			if (sameCategory && (curr - prev == 1)) {
				asc++;
				desc = 1;
			} else if (sameCategory && (curr - prev == -1)) {
				desc++;
				asc = 1;
			} else {
				asc = 1;
				desc = 1;
			}
			if (asc >= minLen || desc >= minLen) {
				return true;
			}
		}
		return false;
	}

	public record ValidationResult(
			boolean valid,
			String code,
			String message,
			String displayReference,
			String normalizedReference
	) {
	}
}
