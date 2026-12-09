package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Enum.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Enum.BlocklistStatus;

public record BlocklistEntryDto(
		Long id,
		String fullName,
		String contactNumber,
		BlocklistReasonCategory reasonCategory,
		String reason,
		boolean permanent,
		LocalDate expiresAt,
		BlocklistStatus status,
		Long createdById,
		String createdByName,
		String liftReason,
		long deniedAttemptsCount,
		Instant createdAt
) {

	public static BlocklistEntryDto from(BlocklistEntry entry, long deniedAttemptsCount) {
		return new BlocklistEntryDto(
				entry.getId(),
				entry.getFullName(),
				entry.getContactNumber(),
				entry.getReasonCategory(),
				entry.getReason(),
				entry.isPermanent(),
				entry.getExpiresAt(),
				entry.getStatus(),
				entry.getCreatedBy() != null ? entry.getCreatedBy().getId() : null,
				entry.getCreatedBy() != null ? entry.getCreatedBy().getFullName() : null,
				entry.getLiftReason(),
				deniedAttemptsCount,
				entry.getCreatedAt()
		);
	}
}
