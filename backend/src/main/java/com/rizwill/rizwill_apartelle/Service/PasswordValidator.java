package com.rizwill.rizwill_apartelle.Service;

import java.nio.charset.StandardCharsets;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;

public final class PasswordValidator {

	public static final int MIN_LENGTH = 8;
	public static final int MAX_BYTES = 72;

	private PasswordValidator() {
	}

	public static boolean exceedsMaxBytes(String password) {
		return password != null && password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES;
	}

	public static boolean isValid(String password) {
		if (password == null || password.length() < MIN_LENGTH || exceedsMaxBytes(password)) {
			return false;
		}
		boolean hasUpper = false;
		boolean hasLower = false;
		boolean hasDigit = false;
		boolean hasSpecial = false;

		for (int i = 0; i < password.length(); i++) {
			char c = password.charAt(i);
			if (Character.isUpperCase(c)) {
				hasUpper = true;
			} else if (Character.isLowerCase(c)) {
				hasLower = true;
			} else if (Character.isDigit(c)) {
				hasDigit = true;
			} else if (!Character.isWhitespace(c)) {
				hasSpecial = true;
			}
		}
		return hasUpper && hasLower && hasDigit && hasSpecial;
	}

	public static void validate(String password) {
		if (exceedsMaxBytes(password)) {
			throw BusinessRuleException.unprocessable(
					"PASSWORD_TOO_LONG",
					"Password must not exceed 72 characters."
			);
		}
		if (!isValid(password)) {
			throw BusinessRuleException.unprocessable(
					"WEAK_PASSWORD",
					"Password must be at least 8 characters and include at least 1 uppercase letter, 1 lowercase letter, 1 number, and 1 special character."
			);
		}
	}
}
