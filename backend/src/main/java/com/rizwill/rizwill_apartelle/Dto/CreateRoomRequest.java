package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Entity.RoomType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateRoomRequest(
		@NotBlank(message = "Room number is required.")
		@Size(max = 50, message = "Room number must not exceed 50 characters.")
		String roomNumber,

		@NotNull(message = "Room type is required.")
		RoomType type,

		@NotNull(message = "Capacity is required.")
		Integer capacity,

		@NotNull(message = "Monthly rate is required.")
		BigDecimal monthlyRate,

		@Size(max = 1000, message = "Notes must not exceed 1000 characters.")
		String notes
) {
}
