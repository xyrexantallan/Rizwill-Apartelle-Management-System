package com.rizwill.rizwill_apartelle.Dto;

import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateRoomStatusRequest(
		@NotNull(message = "Room status is required.")
		RoomStatus status
) {
}
