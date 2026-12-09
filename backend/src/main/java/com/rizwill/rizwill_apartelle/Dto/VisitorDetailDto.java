package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDateTime;

import com.rizwill.rizwill_apartelle.Enum.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Enum.TenantStatus;
import com.rizwill.rizwill_apartelle.Enum.VisitorEntryStatus;

public record VisitorDetailDto(
		Long id,
		String visitorName,
		String contactNumber,
		String maskedContactNumber,
		String purpose,
		Long tenantId,
		String tenantName,
		TenantStatus tenantStatus,
		String roomNumber,
		boolean idVerified,
		LocalDateTime timeIn,
		LocalDateTime timeOut,
		Long recordedById,
		String recordedByName,
		VisitorEntryStatus status,
		Long matchedBlocklistEntryId,
		String matchedBlocklistName,
		BlocklistReasonCategory matchedBlocklistCategory,
		String matchedBlocklistReason,
		String denialReason,
		Long elapsedMinutes,
		boolean flaggedPreviousDay
) {
}
