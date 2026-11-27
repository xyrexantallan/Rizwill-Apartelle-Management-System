package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.Size;

public record DispatchRepairRequest(
		@Size(max = 150, message = "Repairer name must be at most 150 characters.")
		String repairerName,

		@Size(max = 30, message = "Repairer contact must be at most 30 characters.")
		String repairerContact
) {
}
