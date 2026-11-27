package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;
import java.time.LocalDateTime;

import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;

public record VisitorDetailDto(
		Long id,
		String visitorName,
		String normalizedName,
		String contactNumber,
		String maskedContactNumber,
		String purpose,
		Long tenantId,
		String tenantName,
		TenantStatus tenantStatus,
		String roomNumberSnapshot,
		RoomStatus roomStatusSnapshot,
		Integer companionCount,
		boolean hostConfirmed,
		LocalDateTime timeIn,
		LocalDateTime timeOut,
		Long recordedById,
		String recordedByName,
		VisitorEntryStatus status,
		BlocklistMatchType matchType,
		Long matchedBlocklistEntryId,
		String matchedBlocklistName,
		BlocklistReasonCategory matchedBlocklistCategory,
		String matchedBlocklistReason,
		String denialReason,
		boolean warningAcknowledged,
		String warningDetails,
		Long elapsedMinutes,
		boolean flaggedPreviousDay,
		Instant createdAt,
		Instant updatedAt
) {
}
