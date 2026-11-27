package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDateTime;

public record VisitorSuggestionDto(
		String visitorName,
		String contactNumber,
		String maskedContactNumber,
		LocalDateTime lastVisitDate,
		long previouslyDeniedCount
) {
}
