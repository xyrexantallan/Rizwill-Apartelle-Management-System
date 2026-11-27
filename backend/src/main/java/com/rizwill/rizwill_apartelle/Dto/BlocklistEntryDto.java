package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;

public record BlocklistEntryDto(
		Long id,
		String fullName,
		String normalizedName,
		String contactNumber,
		BlocklistReasonCategory reasonCategory,
		String reason,
		boolean permanent,
		LocalDate expiresAt,
		BlocklistStatus status,
		Long createdById,
		String createdByName,
		Long liftedById,
		String liftedByName,
		LocalDateTime liftedAt,
		String liftReason,
		long deniedAttemptsCount,
		Instant createdAt,
		Instant updatedAt
) {

	public static BlocklistEntryDto from(BlocklistEntry entry, long deniedAttemptsCount) {
		return new BlocklistEntryDto(
				entry.getId(),
				entry.getFullName(),
				entry.getNormalizedName(),
				entry.getContactNumber(),
				entry.getReasonCategory(),
				entry.getReason(),
				entry.isPermanent(),
				entry.getExpiresAt(),
				entry.getStatus(),
				entry.getCreatedBy() != null ? entry.getCreatedBy().getId() : null,
				entry.getCreatedBy() != null ? entry.getCreatedBy().getFullName() : null,
				entry.getLiftedBy() != null ? entry.getLiftedBy().getId() : null,
				entry.getLiftedBy() != null ? entry.getLiftedBy().getFullName() : null,
				entry.getLiftedAt(),
				entry.getLiftReason(),
				deniedAttemptsCount,
				entry.getCreatedAt(),
				entry.getUpdatedAt()
		);
	}
}
