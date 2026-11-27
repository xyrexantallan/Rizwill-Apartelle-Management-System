package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;

public record RoomSummaryDto(
		Long id,
		String roomNumber,
		RoomType type,
		BigDecimal monthlyRate,
		RoomStatus status
) {

	public static RoomSummaryDto from(Room room) {
		if (room == null) {
			return null;
		}
		return new RoomSummaryDto(
				room.getId(),
				room.getRoomNumber(),
				room.getType(),
				room.getMonthlyRate(),
				room.getStatus()
		);
	}
}
