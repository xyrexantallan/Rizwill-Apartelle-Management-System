package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotNull;

public record TransferRoomRequest(
		@NotNull(message = "Target room is required.")
		Long targetRoomId
) {
}
