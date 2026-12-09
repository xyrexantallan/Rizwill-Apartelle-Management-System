package com.rizwill.rizwill_apartelle.Entity;

import com.rizwill.rizwill_apartelle.Enum.BillStatus;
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

	@Column(name = "other_charges_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal otherChargesAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal totalAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "paid_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal paidAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "balance_amount", nullable = false, precision = 12, scale = 2)
	private BigDecimal balanceAmount = BigDecimal.ZERO.setScale(2);

	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private BillStatus status = BillStatus.UNPAID;

	@Column(name = "void_reason", length = 1000)
	private String voidReason;

	public Bill() {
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

	public BigDecimal getOtherChargesAmount() {
		return otherChargesAmount;
	}

	public void setOtherChargesAmount(BigDecimal otherChargesAmount) {
		this.otherChargesAmount = otherChargesAmount;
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
}
