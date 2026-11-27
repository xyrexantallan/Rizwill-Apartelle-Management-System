package com.rizwill.rizwill_apartelle.Dto;

import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

public record TenantSummaryDto(
		Long id,
		String fullName,
		String contactNumber,
		TenantStatus status,
		LocalDate moveInDate
) {

	public static TenantSummaryDto from(Tenant tenant) {
		return new TenantSummaryDto(
				tenant.getId(),
				tenant.getFullName(),
				tenant.getContactNumber(),
				tenant.getStatus(),
				tenant.getMoveInDate()
		);
	}
}
