package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;

import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;

public record UserDto(
		Long id,
		String fullName,
		String email,
		Role role,
		boolean active,
		boolean mustChangePassword,
		Instant createdAt,
		Instant updatedAt
) {

	public static UserDto from(User user) {
		return new UserDto(
				user.getId(),
				user.getFullName(),
				user.getEmail(),
				user.getRole(),
				user.isActive(),
				user.isMustChangePassword(),
				user.getCreatedAt(),
				user.getUpdatedAt()
		);
	}
}
