package com.rizwill.rizwill_apartelle.Dto;

public record ForgotPasswordResponse(
		String message,
		String devResetToken,
		String devResetLink
) {
}
