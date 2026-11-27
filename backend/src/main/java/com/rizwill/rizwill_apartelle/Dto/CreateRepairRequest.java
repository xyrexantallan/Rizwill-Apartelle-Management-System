package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateRepairRequest(
		@NotNull(message = "Room is required.")
		Long roomId,

		@NotNull(message = "Category is required.")
		RepairCategory category,

		@NotBlank(message = "Description is required.")
		@Size(max = 2000, message = "Description must be at most 2000 characters.")
		String description,

		@NotNull(message = "Priority is required.")
		RepairPriority priority,

		@NotNull(message = "Estimated cost is required.")
		BigDecimal estimatedCost,

		LocalDate reportedDate
) {
}
