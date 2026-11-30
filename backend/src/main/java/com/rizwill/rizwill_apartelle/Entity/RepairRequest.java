package com.rizwill.rizwill_apartelle.Entity;

import java.math.BigDecimal;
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
		name = "repair_requests",
		indexes = {
				@Index(name = "idx_repairs_room_category_status", columnList = "room_id, category, status"),
				@Index(name = "idx_repairs_status_priority", columnList = "status, priority"),
				@Index(name = "idx_repairs_reported_date", columnList = "reported_date"),
				@Index(name = "idx_repairs_resolved_date", columnList = "resolved_date")
		}
)
public class RepairRequest {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private RepairCategory category;

	@Column(nullable = false, length = 2000)
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private RepairPriority priority;

	@Column(name = "estimated_cost", nullable = false, precision = 12, scale = 2)
	private BigDecimal estimatedCost;

	@Column(name = "actual_cost", precision = 12, scale = 2)
	private BigDecimal actualCost;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private RepairStatus status;

	@Column(name = "reported_date", nullable = false)
	private LocalDate reportedDate;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "reported_by_id")
	private User reportedBy;

	@Column(name = "auto_approved", nullable = false)
	private boolean autoApproved = false;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "approved_by_id")
	private User approvedBy;

	@Column(name = "approved_at")
	private LocalDateTime approvedAt;

	@Column(name = "rejection_reason", length = 1000)
	private String rejectionReason;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "rejected_by_id")
	private User rejectedBy;

	@Column(name = "rejected_at")
	private LocalDateTime rejectedAt;

	@Column(name = "cancel_reason", length = 1000)
	private String cancelReason;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "cancelled_by_id")
	private User cancelledBy;

	@Column(name = "cancelled_at")
	private LocalDateTime cancelledAt;

	@Column(name = "repairer_name", length = 150)
	private String repairerName;

	@Column(name = "repairer_contact", length = 30)
	private String repairerContact;

	@Column(name = "dispatched_at")
	private LocalDateTime dispatchedAt;

	@Column(name = "resolved_date")
	private LocalDate resolvedDate;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "completed_by_id")
	private User completedBy;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	@Column(name = "resubmission_count", nullable = false)
	private int resubmissionCount = 0;

	@Column(name = "history_json", columnDefinition = "TEXT")
	private String historyJson;

	@Version
	@Column(nullable = false)
	private Long version = 0L;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public RepairRequest() {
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

	public Room getRoom() {
		return room;
	}

	public void setRoom(Room room) {
		this.room = room;
	}

	public RepairCategory getCategory() {
		return category;
	}

	public void setCategory(RepairCategory category) {
		this.category = category;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public RepairPriority getPriority() {
		return priority;
	}

	public void setPriority(RepairPriority priority) {
		this.priority = priority;
	}

	public BigDecimal getEstimatedCost() {
		return estimatedCost;
	}

	public void setEstimatedCost(BigDecimal estimatedCost) {
		this.estimatedCost = estimatedCost;
	}

	public BigDecimal getActualCost() {
		return actualCost;
	}

	public void setActualCost(BigDecimal actualCost) {
		this.actualCost = actualCost;
	}

	public RepairStatus getStatus() {
		return status;
	}

	public void setStatus(RepairStatus status) {
		this.status = status;
	}

	public LocalDate getReportedDate() {
		return reportedDate;
	}

	public void setReportedDate(LocalDate reportedDate) {
		this.reportedDate = reportedDate;
	}

	public User getReportedBy() {
		return reportedBy;
	}

	public void setReportedBy(User reportedBy) {
		this.reportedBy = reportedBy;
	}

	public boolean isAutoApproved() {
		return autoApproved;
	}

	public void setAutoApproved(boolean autoApproved) {
		this.autoApproved = autoApproved;
	}

	public User getApprovedBy() {
		return approvedBy;
	}

	public void setApprovedBy(User approvedBy) {
		this.approvedBy = approvedBy;
	}

	public LocalDateTime getApprovedAt() {
		return approvedAt;
	}

	public void setApprovedAt(LocalDateTime approvedAt) {
		this.approvedAt = approvedAt;
	}

	public String getRejectionReason() {
		return rejectionReason;
	}

	public void setRejectionReason(String rejectionReason) {
		this.rejectionReason = rejectionReason;
	}

	public User getRejectedBy() {
		return rejectedBy;
	}

	public void setRejectedBy(User rejectedBy) {
		this.rejectedBy = rejectedBy;
	}

	public LocalDateTime getRejectedAt() {
		return rejectedAt;
	}

	public void setRejectedAt(LocalDateTime rejectedAt) {
		this.rejectedAt = rejectedAt;
	}

	public String getCancelReason() {
		return cancelReason;
	}

	public void setCancelReason(String cancelReason) {
		this.cancelReason = cancelReason;
	}

	public User getCancelledBy() {
		return cancelledBy;
	}

	public void setCancelledBy(User cancelledBy) {
		this.cancelledBy = cancelledBy;
	}

	public LocalDateTime getCancelledAt() {
		return cancelledAt;
	}

	public void setCancelledAt(LocalDateTime cancelledAt) {
		this.cancelledAt = cancelledAt;
	}

	public String getRepairerName() {
		return repairerName;
	}

	public void setRepairerName(String repairerName) {
		this.repairerName = repairerName;
	}

	public String getRepairerContact() {
		return repairerContact;
	}

	public void setRepairerContact(String repairerContact) {
		this.repairerContact = repairerContact;
	}

	public LocalDateTime getDispatchedAt() {
		return dispatchedAt;
	}

	public void setDispatchedAt(LocalDateTime dispatchedAt) {
		this.dispatchedAt = dispatchedAt;
	}

	public LocalDate getResolvedDate() {
		return resolvedDate;
	}

	public void setResolvedDate(LocalDate resolvedDate) {
		this.resolvedDate = resolvedDate;
	}

	public User getCompletedBy() {
		return completedBy;
	}

	public void setCompletedBy(User completedBy) {
		this.completedBy = completedBy;
	}

	public LocalDateTime getCompletedAt() {
		return completedAt;
	}

	public void setCompletedAt(LocalDateTime completedAt) {
		this.completedAt = completedAt;
	}

	public int getResubmissionCount() {
		return resubmissionCount;
	}

	public void setResubmissionCount(int resubmissionCount) {
		this.resubmissionCount = resubmissionCount;
	}

	public String getHistoryJson() {
		return historyJson;
	}

	public void setHistoryJson(String historyJson) {
		this.historyJson = historyJson;
	}

	public Long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}
}
