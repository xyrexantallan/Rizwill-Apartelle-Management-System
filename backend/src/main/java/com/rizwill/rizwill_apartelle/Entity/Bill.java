package com.rizwill.rizwill_apartelle.Entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Monthly bill entity. Active (non-VOIDED) uniqueness per (tenant_id, billing_month) is enforced
 * in BillService via a PESSIMISTIC_WRITE lock on Tenant before duplicate checks, because VOIDED
 * bills may coexist with a replacement bill for the same tenant and billing month (and neither
 * MySQL nor H2 MODE=MySQL supports portable partial unique indexes via JPA @Table).
 */
@Entity
@Table(
		name = "bills",
		indexes = {
				@Index(name = "idx_bills_tenant", columnList = "tenant_id"),
				@Index(name = "idx_bills_room", columnList = "room_id"),
				@Index(name = "idx_bills_month", columnList = "billing_month"),
				@Index(name = "idx_bills_status", columnList = "status"),
				@Index(name = "idx_bills_due_date", columnList = "due_date"),
				@Index(name = "idx_bills_tenant_month_status", columnList = "tenant_id, billing_month, status")
		}
)
public class Bill {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "tenant_id", nullable = false)
	private Tenant tenant;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "room_id", nullable = false)
	private Room room;

	@Column(name = "billing_month", nullable = false, length = 7)
	private String billingMonth;

	@Column(name = "rent_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal rentAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "utilities_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal utilitiesAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "electricity_amount", precision = 12, scale = 2)
	private BigDecimal electricityAmount;

	@Column(name = "electricity_prev_reading", precision = 12, scale = 2)
	private BigDecimal electricityPrevReading;

	@Column(name = "electricity_curr_reading", precision = 12, scale = 2)
	private BigDecimal electricityCurrReading;

	@Column(name = "electricity_rate", precision = 10, scale = 4)
	private BigDecimal electricityRate;

	@Column(name = "water_amount", precision = 12, scale = 2)
	private BigDecimal waterAmount;

	@Column(name = "water_prev_reading", precision = 12, scale = 2)
	private BigDecimal waterPrevReading;

	@Column(name = "water_curr_reading", precision = 12, scale = 2)
	private BigDecimal waterCurrReading;

	@Column(name = "water_rate", precision = 10, scale = 4)
	private BigDecimal waterRate;

	@Column(name = "other_charges_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal otherChargesAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "other_charges_description", length = 500)
	private String otherChargesDescription;

	@Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal totalAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "paid_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal paidAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "balance_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal balanceAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	@Column(length = 1000)
	private String notes;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private BillStatus status = BillStatus.UNPAID;

	@Column(name = "void_reason", length = 1000)
	private String voidReason;

	@Column(name = "void_payment_handling_note", length = 1000)
	private String voidPaymentHandlingNote;

	@Column(name = "voided_at")
	private Instant voidedAt;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "voided_by_id")
	private User voidedBy;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "created_by_id", nullable = false)
	private User createdBy;

	@Version
	@Column(nullable = false)
	private Long version = 0L;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public Bill() {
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

	public Tenant getTenant() {
		return tenant;
	}

	public void setTenant(Tenant tenant) {
		this.tenant = tenant;
	}

	public Room getRoom() {
		return room;
	}

	public void setRoom(Room room) {
		this.room = room;
	}

	public String getBillingMonth() {
		return billingMonth;
	}

	public void setBillingMonth(String billingMonth) {
		this.billingMonth = billingMonth;
	}

	public BigDecimal getRentAmount() {
		return rentAmount;
	}

	public void setRentAmount(BigDecimal rentAmount) {
		this.rentAmount = rentAmount;
	}

	public BigDecimal getUtilitiesAmount() {
		return utilitiesAmount;
	}

	public void setUtilitiesAmount(BigDecimal utilitiesAmount) {
		this.utilitiesAmount = utilitiesAmount;
	}

	public BigDecimal getElectricityAmount() {
		return electricityAmount;
	}

	public void setElectricityAmount(BigDecimal electricityAmount) {
		this.electricityAmount = electricityAmount;
	}

	public BigDecimal getElectricityPrevReading() {
		return electricityPrevReading;
	}

	public void setElectricityPrevReading(BigDecimal electricityPrevReading) {
		this.electricityPrevReading = electricityPrevReading;
	}

	public BigDecimal getElectricityCurrReading() {
		return electricityCurrReading;
	}

	public void setElectricityCurrReading(BigDecimal electricityCurrReading) {
		this.electricityCurrReading = electricityCurrReading;
	}

	public BigDecimal getElectricityRate() {
		return electricityRate;
	}

	public void setElectricityRate(BigDecimal electricityRate) {
		this.electricityRate = electricityRate;
	}

	public BigDecimal getElectricityConsumption() {
		if (electricityPrevReading == null || electricityCurrReading == null) {
			return null;
		}
		return electricityCurrReading.subtract(electricityPrevReading).setScale(2, RoundingMode.HALF_UP);
	}

	public BigDecimal getWaterAmount() {
		return waterAmount;
	}

	public void setWaterAmount(BigDecimal waterAmount) {
		this.waterAmount = waterAmount;
	}

	public BigDecimal getWaterPrevReading() {
		return waterPrevReading;
	}

	public void setWaterPrevReading(BigDecimal waterPrevReading) {
		this.waterPrevReading = waterPrevReading;
	}

	public BigDecimal getWaterCurrReading() {
		return waterCurrReading;
	}

	public void setWaterCurrReading(BigDecimal waterCurrReading) {
		this.waterCurrReading = waterCurrReading;
	}

	public BigDecimal getWaterRate() {
		return waterRate;
	}

	public void setWaterRate(BigDecimal waterRate) {
		this.waterRate = waterRate;
	}

	public BigDecimal getWaterConsumption() {
		if (waterPrevReading == null || waterCurrReading == null) {
			return null;
		}
		return waterCurrReading.subtract(waterPrevReading).setScale(2, RoundingMode.HALF_UP);
	}

	public BigDecimal getOtherChargesAmount() {
		return otherChargesAmount;
	}

	public void setOtherChargesAmount(BigDecimal otherChargesAmount) {
		this.otherChargesAmount = otherChargesAmount;
	}

	public String getOtherChargesDescription() {
		return otherChargesDescription;
	}

	public void setOtherChargesDescription(String otherChargesDescription) {
		this.otherChargesDescription = otherChargesDescription;
	}

	public BigDecimal getTotalAmount() {
		return totalAmount;
	}

	public void setTotalAmount(BigDecimal totalAmount) {
		this.totalAmount = totalAmount;
	}

	public BigDecimal getPaidAmount() {
		return paidAmount;
	}

	public void setPaidAmount(BigDecimal paidAmount) {
		this.paidAmount = paidAmount;
	}

	public BigDecimal getBalanceAmount() {
		return balanceAmount;
	}

	public void setBalanceAmount(BigDecimal balanceAmount) {
		this.balanceAmount = balanceAmount;
	}

	public LocalDate getDueDate() {
		return dueDate;
	}

	public void setDueDate(LocalDate dueDate) {
		this.dueDate = dueDate;
	}

	public String getNotes() {
		return notes;
	}

	public void setNotes(String notes) {
		this.notes = notes;
	}

	public BillStatus getStatus() {
		return status;
	}

	public void setStatus(BillStatus status) {
		this.status = status;
	}

	public String getVoidReason() {
		return voidReason;
	}

	public void setVoidReason(String voidReason) {
		this.voidReason = voidReason;
	}

	public String getVoidPaymentHandlingNote() {
		return voidPaymentHandlingNote;
	}

	public void setVoidPaymentHandlingNote(String voidPaymentHandlingNote) {
		this.voidPaymentHandlingNote = voidPaymentHandlingNote;
	}

	public Instant getVoidedAt() {
		return voidedAt;
	}

	public void setVoidedAt(Instant voidedAt) {
		this.voidedAt = voidedAt;
	}

	public User getVoidedBy() {
		return voidedBy;
	}

	public void setVoidedBy(User voidedBy) {
		this.voidedBy = voidedBy;
	}

	public User getCreatedBy() {
		return createdBy;
	}

	public void setCreatedBy(User createdBy) {
		this.createdBy = createdBy;
	}

	public Long getVersion() {
		return version;
	}

	public void setVersion(Long version) {
		this.version = version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
