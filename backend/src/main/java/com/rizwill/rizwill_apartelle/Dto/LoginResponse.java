package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;

public record LoginResponse(
		String token,
		Instant expiresAt,
		UserDto user
) {
}
