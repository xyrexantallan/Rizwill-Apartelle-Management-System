package com.rizwill.rizwill_apartelle.Common;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class NameNormalizer {

	private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
	private static final Pattern NON_ALNUM_SPACE = Pattern.compile("[^a-z0-9\\s]");
	private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
	private static final Pattern VALID_PERSON_NAME_CHARS = Pattern.compile("^[\\p{L}\\s'’.,\\-]+$");
	private static final Pattern HAS_LETTER = Pattern.compile(".*\\p{L}.*");
	private static final Set<String> SUFFIXES = Set.of("jr", "sr", "ii", "iii", "iv", "v");

	private NameNormalizer() {
	}

	public static String normalizeWhitespace(String input) {
		if (input == null || input.isBlank()) {
			return "";
		}
		return collapseSpaces(input);
	}

	public static String collapseSpacesOrNull(String value) {
		String trimmed = trimToNull(value);
		return trimmed == null ? null : collapseSpaces(trimmed);
	}

	public static String trimToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	public static boolean containsLetter(String raw) {
		return raw != null && HAS_LETTER.matcher(raw).matches();
	}

	public static String normalizeEmail(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}

	public static boolean hasValidPersonNameCharacters(String raw) {
		if (raw == null || raw.isBlank()) {
			return false;
		}
		String trimmed = raw.trim();
		return VALID_PERSON_NAME_CHARS.matcher(trimmed).matches() && HAS_LETTER.matcher(trimmed).matches();
	}

	/**
	 * Normalizes a person's name:
	 * - handles "Last, First [Middle]" -> "first [middle] last" (unless part after comma is only a suffix)
	 * - strips accents/diacritics (NFD)
	 * - strips punctuation and extra spaces
	 * - lowercases
	 * - removes common name suffixes (jr, sr, ii, iii, iv, v)
	 */
	public static String normalize(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String working = stripAccents(raw.trim()).toLowerCase(Locale.ROOT);

		int commaIdx = working.indexOf(',');
		if (commaIdx > 0 && commaIdx < working.length() - 1) {
			String before = working.substring(0, commaIdx).trim();
			String after = working.substring(commaIdx + 1).trim();
			String afterClean = collapseSpaces(NON_ALNUM_SPACE.matcher(after).replaceAll(" "));
			if (!afterClean.isEmpty() && !isAllSuffixes(afterClean)) {
				working = after + " " + before;
			} else {
				working = before + " " + after;
			}
		}

		working = NON_ALNUM_SPACE.matcher(working).replaceAll(" ");
		working = collapseSpaces(working);
		if (working.isEmpty()) {
			return "";
		}

		String[] rawTokens = working.split(" ");
		List<String> filtered = new ArrayList<>(rawTokens.length);
		for (String token : rawTokens) {
			if (!token.isEmpty() && !SUFFIXES.contains(token)) {
				filtered.add(token);
			}
		}
		return String.join(" ", filtered);
	}

	public static int countParts(String rawOrNormalized) {
		String norm = normalize(rawOrNormalized);
		if (norm.isEmpty()) {
			return 0;
		}
		return norm.split(" ").length;
	}

	/**
	 * Checks similarity between two already-normalized names (also tolerates unnormalized inputs):
	 * true if exact match, Levenshtein distance <= 2, or missing middle name where first+last match.
	 */
	public static boolean isSimilar(String normA, String normB) {
		String a = normalize(normA);
		String b = normalize(normB);
		if (a.isEmpty() || b.isEmpty()) {
			return false;
		}
		if (a.equals(b)) {
			return true;
		}
		if (levenshteinDistance(a, b) <= 2) {
			return true;
		}
		String[] partsA = a.split(" ");
		String[] partsB = b.split(" ");
		return matchesWithoutMiddleName(partsA, partsB) || matchesWithoutMiddleName(partsB, partsA);
	}

	public static int levenshteinDistance(String a, String b) {
		if (a == null || b == null) {
			return Integer.MAX_VALUE;
		}
		int lenA = a.length();
		int lenB = b.length();
		int[] prev = new int[lenB + 1];
		int[] curr = new int[lenB + 1];
		for (int j = 0; j <= lenB; j++) {
			prev[j] = j;
		}
		for (int i = 1; i <= lenA; i++) {
			curr[0] = i;
			char ca = a.charAt(i - 1);
			for (int j = 1; j <= lenB; j++) {
				int cost = (ca == b.charAt(j - 1)) ? 0 : 1;
				curr[j] = Math.min(
						Math.min(curr[j - 1] + 1, prev[j] + 1),
						prev[j - 1] + cost
				);
			}
			int[] tmp = prev;
			prev = curr;
			curr = tmp;
		}
		return prev[lenB];
	}

	private static boolean matchesWithoutMiddleName(String[] shorter, String[] longer) {
		if (shorter.length < 2 || longer.length <= shorter.length) {
			return false;
		}
		// Standard 2-part "first last" vs 3+ part "first [middle...] last"
		if (shorter.length == 2) {
			return shorter[0].equals(longer[0]) && shorter[1].equals(longer[longer.length - 1]);
		}
		// Compound surname support, e.g., "juan dela cruz" vs "juan santos dela cruz"
		if (!shorter[0].equals(longer[0])) {
			return false;
		}
		int suffixLen = shorter.length - 1;
		for (int i = 0; i < suffixLen; i++) {
			if (!shorter[shorter.length - 1 - i].equals(longer[longer.length - 1 - i])) {
				return false;
			}
		}
		return true;
	}

	private static boolean isAllSuffixes(String text) {
		for (String part : text.split(" ")) {
			if (!part.isEmpty() && !SUFFIXES.contains(part)) {
				return false;
			}
		}
		return true;
	}

	private static String stripAccents(String input) {
		String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
		return COMBINING_MARKS.matcher(decomposed).replaceAll("");
	}

	private static String collapseSpaces(String input) {
		return MULTI_SPACE.matcher(input.trim()).replaceAll(" ");
	}
}
