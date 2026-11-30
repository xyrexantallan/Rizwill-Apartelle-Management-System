package com.rizwill.rizwill_apartelle.Entity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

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
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(
		name = "blocklist_entries",
		indexes = {
				@Index(name = "idx_blocklist_status", columnList = "status"),
				@Index(name = "idx_blocklist_normalized_name", columnList = "normalized_name"),
				@Index(name = "idx_blocklist_contact", columnList = "contact_number"),
				@Index(name = "idx_blocklist_category", columnList = "reason_category"),
				@Index(name = "idx_blocklist_expires_at", columnList = "expires_at")
		}
)
public class BlocklistEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "full_name", nullable = false, length = 150)
	private String fullName;

	@Column(name = "normalized_name", nullable = false, length = 150)
	private String normalizedName;

	@Column(name = "contact_number", length = 20)
	private String contactNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "reason_category", nullable = false, length = 30)
	private BlocklistReasonCategory reasonCategory;

	@Column(nullable = false, length = 1000)
	private String reason;

	@Column(name = "is_permanent", nullable = false)
	private boolean permanent;

	@Column(name = "expires_at")
	private LocalDate expiresAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private BlocklistStatus status = BlocklistStatus.ACTIVE;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "created_by_id", nullable = false)
	private User createdBy;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "lifted_by_id")
	private User liftedBy;

	@Column(name = "lifted_at")
	private LocalDateTime liftedAt;

	@Column(name = "lift_reason", length = 500)
	private String liftReason;

	@Version
	@Column(nullable = false)
	private Long version = 0L;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public BlocklistEntry() {
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (this.createdAt == null) {
			this.createdAt = now;
		}
		if (this.updatedAt == null) {
			this.updatedAt = now;
		}
	}

	@PreUpdate
	void onUpdate() {
		this.updatedAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public String getFullName() {
		return fullName;
	}

	public void setFullName(String fullName) {
		this.fullName = fullName;
	}

	public String getNormalizedName() {
		return normalizedName;
	}

	public void setNormalizedName(String normalizedName) {
		this.normalizedName = normalizedName;
	}

	public String getContactNumber() {
		return contactNumber;
	}

	public void setContactNumber(String contactNumber) {
		this.contactNumber = contactNumber;
	}

	public BlocklistReasonCategory getReasonCategory() {
		return reasonCategory;
	}

	public void setReasonCategory(BlocklistReasonCategory reasonCategory) {
		this.reasonCategory = reasonCategory;
	}

	public String getReason() {
		return reason;
	}

	public void setReason(String reason) {
		this.reason = reason;
	}

	public boolean isPermanent() {
		return permanent;
	}

	public void setPermanent(boolean permanent) {
		this.permanent = permanent;
	}

	public LocalDate getExpiresAt() {
		return expiresAt;
	}

	public void setExpiresAt(LocalDate expiresAt) {
		this.expiresAt = expiresAt;
	}

	public BlocklistStatus getStatus() {
		return status;
	}

	public void setStatus(BlocklistStatus status) {
		this.status = status;
	}

	public User getCreatedBy() {
		return createdBy;
	}

	public void setCreatedBy(User createdBy) {
		this.createdBy = createdBy;
	}

	public User getLiftedBy() {
		return liftedBy;
	}

	public void setLiftedBy(User liftedBy) {
		this.liftedBy = liftedBy;
	}

	public LocalDateTime getLiftedAt() {
		return liftedAt;
	}

	public void setLiftedAt(LocalDateTime liftedAt) {
		this.liftedAt = liftedAt;
	}

	public String getLiftReason() {
		return liftReason;
	}

	public void setLiftReason(String liftReason) {
		this.liftReason = liftReason;
	}

	public Long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
