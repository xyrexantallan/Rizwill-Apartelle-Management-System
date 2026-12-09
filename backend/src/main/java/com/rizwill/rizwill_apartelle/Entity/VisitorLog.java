package com.rizwill.rizwill_apartelle.Entity;

import com.rizwill.rizwill_apartelle.Enum.VisitorEntryStatus;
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
import jakarta.persistence.Table;

@Entity
@Table(
		name = "visitor_logs",
		indexes = {
				@Index(name = "idx_visitor_status", columnList = "status"),
				@Index(name = "idx_visitor_time_in", columnList = "time_in"),
				@Index(name = "idx_visitor_time_out", columnList = "time_out"),
				@Index(name = "idx_visitor_contact", columnList = "contact_number"),
				@Index(name = "idx_visitor_name", columnList = "visitor_name"),
				@Index(name = "idx_visitor_tenant", columnList = "tenant_id"),
				@Index(name = "idx_visitor_blocklist_entry", columnList = "matched_blocklist_entry_id")
		}
)
public class VisitorLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "visitor_name", nullable = false, length = 150)
	private String visitorName;

	@Column(name = "contact_number", length = 50)
	private String contactNumber;

	@Column(nullable = false, length = 300)
	private String purpose;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tenant_id", nullable = false)
	private Tenant tenant;

	@Column(name = "id_verified", nullable = false)
	private boolean idVerified = false;

	@Column(name = "time_in", nullable = false)
	private LocalDateTime timeIn;

	@Column(name = "time_out")
	private LocalDateTime timeOut;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "recorded_by_id", nullable = false)
	private User recordedBy;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private VisitorEntryStatus status;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "matched_blocklist_entry_id")
	private BlocklistEntry matchedBlocklistEntry;

	@Column(name = "denial_reason", length = 500)
	private String denialReason;

	public VisitorLog() {
	}

	public Long getId() {
		return id;
	}

	public String getVisitorName() {
		return visitorName;
	}

	public void setVisitorName(String visitorName) {
		this.visitorName = visitorName;
	}

	public String getContactNumber() {
		return contactNumber;
	}

	public void setContactNumber(String contactNumber) {
		this.contactNumber = contactNumber;
	}

	public String getPurpose() {
		return purpose;
	}

	public void setPurpose(String purpose) {
		this.purpose = purpose;
	}

	public Tenant getTenant() {
		return tenant;
	}

	public void setTenant(Tenant tenant) {
		this.tenant = tenant;
	}

	public boolean isIdVerified() {
		return idVerified;
	}

	public void setIdVerified(boolean idVerified) {
		this.idVerified = idVerified;
	}

	public LocalDateTime getTimeIn() {
		return timeIn;
	}

	public void setTimeIn(LocalDateTime timeIn) {
		this.timeIn = timeIn;
	}

	public LocalDateTime getTimeOut() {
		return timeOut;
	}

	public void setTimeOut(LocalDateTime timeOut) {
		this.timeOut = timeOut;
	}

	public User getRecordedBy() {
		return recordedBy;
	}

	public void setRecordedBy(User recordedBy) {
		this.recordedBy = recordedBy;
	}

	public VisitorEntryStatus getStatus() {
		return status;
	}

	public void setStatus(VisitorEntryStatus status) {
		this.status = status;
	}

	public BlocklistEntry getMatchedBlocklistEntry() {
		return matchedBlocklistEntry;
	}

	public void setMatchedBlocklistEntry(BlocklistEntry matchedBlocklistEntry) {
		this.matchedBlocklistEntry = matchedBlocklistEntry;
	}

	public String getDenialReason() {
		return denialReason;
	}

	public void setDenialReason(String denialReason) {
		this.denialReason = denialReason;
	}
}
