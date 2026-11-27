package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDateTime;

import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateVisitorLogRequest(
		@NotBlank(message = "Visitor name is required.")
		@Size(max = 150, message = "Visitor name must not exceed 150 characters.")
		String visitorName,

		@NotBlank(message = "Contact number is required.")
		@Size(max = 50, message = "Contact number must not exceed 50 characters.")
		String contactNumber,

		@NotBlank(message = "Purpose of visit is required.")
		@Size(max = 300, message = "Purpose must not exceed 300 characters.")
		String purpose,

		@NotNull(message = "Tenant is required.")
		Long tenantId,

		@Min(value = 0, message = "Companion count cannot be negative.")
		Integer companionCount,

		boolean hostConfirmed,

		LocalDateTime timeOut,

		LocalDateTime timeIn,

		VisitorEntryStatus status
) {
}
