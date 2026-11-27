package com.rizwill.rizwill_apartelle.Entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(
		name = "audit_logs",
		indexes = {
				@Index(name = "idx_audit_created_at", columnList = "created_at"),
				@Index(name = "idx_audit_action", columnList = "action"),
				@Index(name = "idx_audit_entity", columnList = "entity_type, entity_id"),
				@Index(name = "idx_audit_performed_by", columnList = "performed_by_id")
		}
)
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "performed_by_id", updatable = false)
	private User performedBy;

	@Column(name = "performed_by_name", nullable = false, updatable = false, length = 150)
	private String performedByName;

	@Enumerated(EnumType.STRING)
	@Column(name = "performed_by_role", nullable = false, updatable = false, length = 30)
	private Role performedByRole;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 50)
	private AuditAction action;

	@Enumerated(EnumType.STRING)
	@Column(name = "entity_type", nullable = false, updatable = false, length = 30)
	private AuditEntityType entityType;

	@Column(name = "entity_id", updatable = false)
	private Long entityId;

	@Column(nullable = false, updatable = false, length = 1000)
	private String description;

	@Column(name = "old_values", updatable = false, columnDefinition = "TEXT")
	private String oldValues;

	@Column(name = "new_values", updatable = false, columnDefinition = "TEXT")
	private String newValues;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AuditLog() {
	}

	public AuditLog(
			User performedBy,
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
		this.performedBy = performedBy;
		this.performedByName = performedByName;
		this.performedByRole = performedByRole;
		this.action = action;
		this.entityType = entityType;
		this.entityId = entityId;
		this.description = description;
		this.oldValues = oldValues;
		this.newValues = newValues;
		this.createdAt = createdAt != null ? createdAt : Instant.now();
	}

	public Long getId() {
		return id;
	}

	public User getPerformedBy() {
		return performedBy;
	}

	public String getPerformedByName() {
		return performedByName;
	}

	public Role getPerformedByRole() {
		return performedByRole;
	}

	public AuditAction getAction() {
		return action;
	}

	public AuditEntityType getEntityType() {
		return entityType;
	}

	public Long getEntityId() {
		return entityId;
	}

	public String getDescription() {
		return description;
	}

	public String getOldValues() {
		return oldValues;
	}

	public String getNewValues() {
		return newValues;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
