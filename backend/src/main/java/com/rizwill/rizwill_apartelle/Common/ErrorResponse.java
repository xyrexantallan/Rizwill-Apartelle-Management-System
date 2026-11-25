package com.rizwill.rizwill_apartelle.Common;

import java.time.OffsetDateTime;
import java.util.Map;

public record ErrorResponse(
		int status,
		String code,
		String message,
		Map<String, String> fieldErrors,
		Map<String, Object> details,
		OffsetDateTime timestamp
) {
}
