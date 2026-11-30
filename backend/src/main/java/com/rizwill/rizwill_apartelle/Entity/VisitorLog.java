package com.rizwill.rizwill_apartelle.Entity;

import java.time.Instant;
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
		name = "visitor_logs",
		indexes = {
				@Index(name = "idx_visitor_status", columnList = "status"),
				@Index(name = "idx_visitor_time_in", columnList = "time_in"),
				@Index(name = "idx_visitor_time_out", columnList = "time_out"),
				@Index(name = "idx_visitor_contact", columnList = "contact_number"),
				@Index(name = "idx_visitor_normalized_name", columnList = "normalized_name"),
				@Index(name = "idx_visitor_tenant", columnList = "tenant_id"),
				@Index(name = "idx_visitor_blocklist_entry", columnList = "matched_blocklist_entry_id"),
				@Index(name = "idx_visitor_match_type", columnList = "match_type")
		}
)
public class VisitorLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "visitor_name", nullable = false, length = 150)
	private String visitorName;

	@Column(name = "normalized_name", nullable = false, length = 150)
	private String normalizedName;

	@Column(name = "contact_number", length = 50)
	private String contactNumber;

	@Column(nullable = false, length = 300)
	private String purpose;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tenant_id", nullable = false)
	private Tenant tenant;

	@Column(name = "room_number_snapshot", length = 50)
	private String roomNumberSnapshot;

	@Enumerated(EnumType.STRING)
	@Column(name = "room_status_snapshot", length = 30)
	private RoomStatus roomStatusSnapshot;

	@Column(name = "id_verified", nullable = false)
	private boolean idVerified = false;

	@Column(name = "host_confirmed", nullable = false)
	private boolean hostConfirmed = false;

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

	@Enumerated(EnumType.STRING)
	@Column(name = "match_type", nullable = false, length = 30)
	private BlocklistMatchType matchType = BlocklistMatchType.NONE;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "matched_blocklist_entry_id")
	private BlocklistEntry matchedBlocklistEntry;

	@Column(name = "denial_reason", length = 500)
	private String denialReason;

	@Column(name = "warning_acknowledged", nullable = false)
	private boolean warningAcknowledged = false;

	@Column(name = "warning_details", length = 500)
	private String warningDetails;

	@Version
	@Column(nullable = false)
	private Long version = 0L;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public VisitorLog() {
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
		if (this.matchType == null) {
			this.matchType = BlocklistMatchType.NONE;
		}
	}

	@PreUpdate
	void onUpdate() {
		this.updatedAt = Instant.now();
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

	public String getRoomNumberSnapshot() {
		return roomNumberSnapshot;
	}

	public void setRoomNumberSnapshot(String roomNumberSnapshot) {
		this.roomNumberSnapshot = roomNumberSnapshot;
	}

	public RoomStatus getRoomStatusSnapshot() {
		return roomStatusSnapshot;
	}

	public void setRoomStatusSnapshot(RoomStatus roomStatusSnapshot) {
		this.roomStatusSnapshot = roomStatusSnapshot;
	}

	public boolean isIdVerified() {
		return idVerified;
	}

	public void setIdVerified(boolean idVerified) {
		this.idVerified = idVerified;
	}

	public boolean isHostConfirmed() {
		return hostConfirmed;
	}

	public void setHostConfirmed(boolean hostConfirmed) {
		this.hostConfirmed = hostConfirmed;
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

	public BlocklistMatchType getMatchType() {
		return matchType;
	}

	public void setMatchType(BlocklistMatchType matchType) {
		this.matchType = matchType;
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

	public boolean isWarningAcknowledged() {
		return warningAcknowledged;
	}

	public void setWarningAcknowledged(boolean warningAcknowledged) {
		this.warningAcknowledged = warningAcknowledged;
	}

	public String getWarningDetails() {
		return warningDetails;
	}

	public void setWarningDetails(String warningDetails) {
		this.warningDetails = warningDetails;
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
