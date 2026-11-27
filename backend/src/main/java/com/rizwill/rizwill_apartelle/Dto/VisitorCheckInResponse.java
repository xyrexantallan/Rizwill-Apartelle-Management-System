package com.rizwill.rizwill_apartelle.Dto;

import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;

public record VisitorCheckInResponse(
		String decision,
		String message,
		BlocklistMatchType matchType,
		VisitorDetailDto visitorLog,
		BlocklistEntryDto matchedBlocklistEntry
) {
}
