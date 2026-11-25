package com.rizwill.rizwill_apartelle.Dto;

public record LoginResponse(
		String token,
		UserDto user
) {
}
