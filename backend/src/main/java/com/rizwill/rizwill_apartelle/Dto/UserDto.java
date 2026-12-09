package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;

import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Entity.User;

public record UserDto(
		Long id,
		String fullName,
		String email,
		Role role,
		boolean active,
		Instant createdAt
) {

	public static UserDto from(User user) {
		return new UserDto(
				user.getId(),
				user.getFullName(),
				user.getEmail(),
				user.getRole(),
				user.isActive(),
				user.getCreatedAt()
		);
	}
}
