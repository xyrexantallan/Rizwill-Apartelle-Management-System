package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Service.TenantUnpaidBalanceLookup.UnpaidBalanceSummary;

public record TenantDto(
		Long id,
		String fullName,
		String normalizedName,
		String contactNumber,
		String emergencyContactName,
		String emergencyContactNumber,
		LocalDate moveInDate,
		LocalDate moveOutDate,
		TenantStatus status,
		Long roomId,
		String roomNumber,
		RoomSummaryDto room,
		Long unpaidBillCount,
		BigDecimal unpaidBalance,
		Instant createdAt,
		Instant updatedAt
) {

	public static TenantDto from(Tenant tenant) {
		return from(tenant, null);
	}

	public static TenantDto from(Tenant tenant, UnpaidBalanceSummary unpaidSummary) {
		Room room = tenant.getRoom();
		return new TenantDto(
				tenant.getId(),
				tenant.getFullName(),
				tenant.getNormalizedName(),
				tenant.getContactNumber(),
				tenant.getEmergencyContactName(),
				tenant.getEmergencyContactNumber(),
				tenant.getMoveInDate(),
				tenant.getMoveOutDate(),
				tenant.getStatus(),
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				RoomSummaryDto.from(room),
				unpaidSummary != null ? unpaidSummary.unpaidBillCount() : null,
				unpaidSummary != null ? unpaidSummary.unpaidBalance() : null,
				tenant.getCreatedAt(),
				tenant.getUpdatedAt()
		);
	}
}
