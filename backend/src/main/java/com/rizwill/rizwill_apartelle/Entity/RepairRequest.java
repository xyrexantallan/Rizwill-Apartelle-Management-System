package com.rizwill.rizwill_apartelle.Entity;

import com.rizwill.rizwill_apartelle.Enum.RepairCategory;
import com.rizwill.rizwill_apartelle.Enum.RepairPriority;
import com.rizwill.rizwill_apartelle.Enum.RepairStatus;
import java.math.BigDecimal;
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
import jakarta.persistence.Table;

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

	@Column(name = "repairer_name", length = 150)
	private String repairerName;

	@Column(name = "repairer_contact", length = 30)
	private String repairerContact;

	@Column(name = "resolved_date")
	private LocalDate resolvedDate;

	@Column(length = 1000)
	private String remarks;

	public RepairRequest() {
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

	public LocalDate getResolvedDate() {
		return resolvedDate;
	}

	public void setResolvedDate(LocalDate resolvedDate) {
		this.resolvedDate = resolvedDate;
	}

	public String getRemarks() {
		return remarks;
	}

	public void setRemarks(String remarks) {
		this.remarks = remarks;
	}
}
