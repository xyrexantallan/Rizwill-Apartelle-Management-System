package com.rizwill.rizwill_apartelle.Dto;

public record VisitorCheckInResponse(
		String decision,
		String message,
		VisitorDetailDto visitorLog,
		BlocklistEntryDto matchedBlocklistEntry
) {
}
