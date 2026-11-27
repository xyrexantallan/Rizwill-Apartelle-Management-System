package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotNull;

public record AssignRoomRequest(
		@NotNull(message = "Room is required.")
		Long roomId
) {
}
