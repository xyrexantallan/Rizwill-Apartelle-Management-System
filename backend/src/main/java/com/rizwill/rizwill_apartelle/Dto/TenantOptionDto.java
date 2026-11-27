package com.rizwill.rizwill_apartelle.Dto;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

public record TenantOptionDto(
		Long id,
		String fullName,
		TenantStatus status,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus
) {

	public static TenantOptionDto from(Tenant tenant) {
		Room room = tenant.getRoom();
		return new TenantOptionDto(
				tenant.getId(),
				tenant.getFullName(),
				tenant.getStatus(),
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null
		);
	}
}
