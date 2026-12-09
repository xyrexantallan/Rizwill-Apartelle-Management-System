package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomType;

public record RoomDto(
		Long id,
		String roomNumber,
		RoomType type,
		int capacity,
		BigDecimal monthlyRate,
		RoomStatus status,
		long activeTenantCount,
		List<TenantSummaryDto> occupants,
		Instant createdAt
) {

	public static RoomDto from(Room room, long activeTenantCount, List<TenantSummaryDto> occupants) {
		return new RoomDto(
				room.getId(),
				room.getRoomNumber(),
				room.getType(),
				room.getCapacity(),
				room.getMonthlyRate(),
				room.getStatus(),
				activeTenantCount,
				occupants != null ? occupants : List.of(),
				room.getCreatedAt()
		);
	}

	public static RoomDto from(Room room, long activeTenantCount) {
		return from(room, activeTenantCount, List.of());
	}
}
