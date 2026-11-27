package com.rizwill.rizwill_apartelle.Dto;

public record VisitorSummaryDto(
		long visitorsToday,
		long deniedToday,
		long currentlyInside,
		long previousDayOpenCount
) {
}
