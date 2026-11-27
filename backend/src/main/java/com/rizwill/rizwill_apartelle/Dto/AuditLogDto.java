package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;

import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;

public record AuditLogDto(
		Long id,
		Long performedById,
		String performedByName,
		Role performedByRole,
		AuditAction action,
		AuditEntityType entityType,
		Long entityId,
		String description,
		String oldValues,
		String newValues,
		Instant createdAt
) {

	public static AuditLogDto from(AuditLog log) {
		return new AuditLogDto(
				log.getId(),
				log.getPerformedBy() != null ? log.getPerformedBy().getId() : null,
				log.getPerformedByName(),
				log.getPerformedByRole(),
				log.getAction(),
				log.getEntityType(),
				log.getEntityId(),
				log.getDescription(),
				log.getOldValues(),
				log.getNewValues(),
				log.getCreatedAt()
		);
	}
}
