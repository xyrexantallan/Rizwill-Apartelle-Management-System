package com.rizwill.rizwill_apartelle.Common;

import java.util.regex.Pattern;

public final class PhoneNormalizer {

	private static final Pattern PH_MOBILE_PATTERN = Pattern.compile("^09\\d{9}$");
	private static final Pattern STRIP_FORMATTING = Pattern.compile("[\\s\\-().]+");

	private PhoneNormalizer() {
	}

	/**
	 * Standardizes PH mobile numbers (09..., +639..., 639..., with spaces/dashes/parens)
	 * to 09XXXXXXXXX. Returns null if input is null or blank.
	 */
	public static String normalize(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		if (trimmed.isEmpty()) {
			return null;
		}
		String cleaned = STRIP_FORMATTING.matcher(trimmed).replaceAll("");
		if (cleaned.startsWith("+639") && cleaned.length() == 13) {
			return "0" + cleaned.substring(3);
		}
		if (cleaned.startsWith("639") && cleaned.length() == 12) {
			return "0" + cleaned.substring(2);
		}
		if (cleaned.startsWith("+6309") && cleaned.length() == 14) {
			return cleaned.substring(3);
		}
		return cleaned;
	}

	public static boolean isValidPhMobile(String raw) {
		String normalized = normalize(raw);
		return normalized != null && PH_MOBILE_PATTERN.matcher(normalized).matches();
	}

	/**
	 * Detects obviously fake PH mobile numbers:
	 * - invalid format
	 * - all digits after 09 identical (e.g., 09111111111, 09000000000)
	 * - 7+ consecutive identical digits (e.g., 09170000000)
	 * - repeated 2-digit or 3-digit patterns after 09 (e.g., 09121212121, 09123123123)
	 * - ascending or descending 6+ digit sequential runs (e.g., 09123456789, 09987654321)
	 */
	public static boolean isObviouslyFake(String raw) {
		String normalized = normalize(raw);
		if (normalized == null || !PH_MOBILE_PATTERN.matcher(normalized).matches()) {
			return true;
		}
		String tail = normalized.substring(2); // 9 digits after "09"

		// All identical digits after 09
		if (allSameChar(tail)) {
			return true;
		}

		// 7+ consecutive identical digits anywhere in tail
		if (hasConsecutiveRun(tail, 7)) {
			return true;
		}

		// Repeated 2-digit pattern (e.g. 121212121) or 3-digit pattern (e.g. 123123123)
		if (isRepeatedPattern(tail, 2) || isRepeatedPattern(tail, 3)) {
			return true;
		}

		// Ascending or descending 6+ digit sequential run anywhere in the 11 digits or 9-digit tail
		if (hasSequentialRun(tail, 6) || hasSequentialRun(normalized, 6)) {
			return true;
		}

		return false;
	}

	/**
	 * Normalizes and validates a PH mobile number, throwing BusinessRuleException on invalid or obviously fake input.
	 */
	public static String normalizeAndValidate(String raw, String fieldLabel) {
		String label = (fieldLabel == null || fieldLabel.isBlank()) ? "Phone number" : fieldLabel;
		String normalized = normalize(raw);
		if (normalized == null || !PH_MOBILE_PATTERN.matcher(normalized).matches()) {
			throw BusinessRuleException.unprocessable(
					"INVALID_PHONE",
					label + " must be a valid Philippine mobile number (09XXXXXXXXX)."
			);
		}
		if (isObviouslyFake(normalized)) {
			throw BusinessRuleException.unprocessable(
					"FAKE_PHONE",
					label + " appears to be an invalid or placeholder number."
			);
		}
		return normalized;
	}

	/**
	 * Masks a phone number for privacy displays (e.g., "0917 ••• 4567").
	 */
	public static String maskPhone(String phone) {
		if (phone == null || phone.isBlank()) {
			return "";
		}
		String normalized = normalize(phone);
		if (normalized == null) {
			return "";
		}
		if (normalized.length() >= 8) {
			return normalized.substring(0, 4) + " ••• " + normalized.substring(normalized.length() - 4);
		}
		if (normalized.length() >= 4) {
			return normalized.substring(0, 2) + " ••• " + normalized.substring(normalized.length() - 2);
		}
		return "•••";
	}

	/**
	 * Computes Hamming distance between two normalized phone numbers.
	 * Returns Integer.MAX_VALUE if either is null or their lengths differ.
	 */
	public static int hammingDistance(String a, String b) {
		String normA = normalize(a);
		String normB = normalize(b);
		if (normA == null || normB == null || normA.length() != normB.length()) {
			return Integer.MAX_VALUE;
		}
		int distance = 0;
		for (int i = 0; i < normA.length(); i++) {
			if (normA.charAt(i) != normB.charAt(i)) {
				distance++;
			}
		}
		return distance;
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
			int diff = s.charAt(i) - s.charAt(i - 1);
			if (diff == 1) {
				asc++;
				desc = 1;
			} else if (diff == -1) {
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
}
