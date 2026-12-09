package com.rizwill.rizwill_apartelle.Entity;

import com.rizwill.rizwill_apartelle.Enum.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Enum.BlocklistStatus;
import java.time.Instant;
import java.time.LocalDate;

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
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

@Entity
@Table(
		name = "blocklist_entries",
		indexes = {
				@Index(name = "idx_blocklist_status", columnList = "status"),
				@Index(name = "idx_blocklist_full_name", columnList = "full_name"),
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

	@Column(name = "contact_number", length = 20)
	private String contactNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "reason_category", nullable = false, length = 30)
	private BlocklistReasonCategory reasonCategory;

	@Column(nullable = false, length = 1000)
	private String reason;

	@Column(name = "expires_at")
	private LocalDate expiresAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private BlocklistStatus status = BlocklistStatus.ACTIVE;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "created_by_id", nullable = false)
	private User createdBy;

	@Column(name = "lift_reason", length = 500)
	private String liftReason;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	public BlocklistEntry() {
	}

	@PrePersist
	void onCreate() {
		if (this.createdAt == null) {
			this.createdAt = Instant.now();
		}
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

	@Transient
	public boolean isPermanent() {
		return expiresAt == null;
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

	public String getLiftReason() {
		return liftReason;
	}

	public void setLiftReason(String liftReason) {
		this.liftReason = liftReason;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
