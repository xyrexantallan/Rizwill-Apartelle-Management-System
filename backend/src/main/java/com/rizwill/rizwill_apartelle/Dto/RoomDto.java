package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;

public record RoomDto(
		Long id,
		String roomNumber,
		String normalizedRoomNumber,
		RoomType type,
		int capacity,
		BigDecimal monthlyRate,
		RoomStatus status,
		String notes,
		long activeTenantCount,
		List<TenantSummaryDto> occupants,
		Long version,
		Instant createdAt,
		Instant updatedAt
) {

	public static RoomDto from(Room room, long activeTenantCount, List<TenantSummaryDto> occupants) {
		return new RoomDto(
				room.getId(),
				room.getRoomNumber(),
				room.getNormalizedRoomNumber(),
				room.getType(),
				room.getCapacity(),
				room.getMonthlyRate(),
				room.getStatus(),
				room.getNotes(),
				activeTenantCount,
				occupants != null ? occupants : List.of(),
				room.getVersion(),
				room.getCreatedAt(),
				room.getUpdatedAt()
		);
	}

	public static RoomDto from(Room room, long activeTenantCount) {
		return from(room, activeTenantCount, List.of());
	}
}
