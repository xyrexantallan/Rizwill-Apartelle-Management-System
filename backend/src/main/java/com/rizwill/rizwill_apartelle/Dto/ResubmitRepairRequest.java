package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import jakarta.validation.constraints.Size;

public record ResubmitRepairRequest(
		Long roomId,

		RepairCategory category,

		@Size(max = 2000, message = "Description must be at most 2000 characters.")
		String description,

		RepairPriority priority,

		BigDecimal estimatedCost,

		LocalDate reportedDate
) {
}
