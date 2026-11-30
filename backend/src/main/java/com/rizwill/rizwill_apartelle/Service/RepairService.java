package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Common.AuditMapBuilder;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.CancelRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CompleteRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.DispatchRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RejectRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RepairDto;
import com.rizwill.rizwill_apartelle.Dto.RepairHistoryEntry;
import com.rizwill.rizwill_apartelle.Dto.RepairSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.ResubmitRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateRepairRequest;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;

@Service
public class RepairService {

	private static final Logger log = LoggerFactory.getLogger(RepairService.class);

	public static final BigDecimal MAX_REPAIR_COST = new BigDecimal("1000000.00");
	private static final BigDecimal DEFAULT_CARETAKER_OVERRUN_PERCENT = new BigDecimal("20.00");
	private static final LocalDate MIN_REPORTED_DATE = LocalDate.of(2015, 1, 1);
	private static final int MIN_DESCRIPTION_LENGTH = 5;
	private static final int MIN_REASON_LENGTH = 5;
	private static final int MIN_REPAIRER_NAME_LENGTH = 2;

	private final RepairRequestRepository repairRepository;
	private final RoomRepository roomRepository;
	private final AppSettingService appSettingService;
	private final AuditService auditService;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	public RepairService(
			RepairRequestRepository repairRepository,
			RoomRepository roomRepository,
			AppSettingService appSettingService,
			AuditService auditService,
			ObjectMapper objectMapper,
			Clock clock
	) {
		this.repairRepository = repairRepository;
		this.roomRepository = roomRepository;
		this.appSettingService = appSettingService;
		this.auditService = auditService;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<RepairDto> listRepairs(
			RepairStatus status,
			Long roomId,
			RepairPriority priority,
			RepairCategory category,
			LocalDate dateFrom,
			LocalDate dateTo,
			String search,
			Pageable pageable
	) {
		SpecUtils.validateDateRange(dateFrom, dateTo, "End date cannot be earlier than start date.");
		Specification<RepairRequest> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("status"), status);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("room").get("id"), roomId);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("priority"), priority);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("category"), category);
			SpecUtils.addLocalDateRange(predicates, cb, root.get("reportedDate"), dateFrom, dateTo);
			if (search != null && !search.isBlank()) {
				Join<RepairRequest, Room> roomJoin = root.join("room", JoinType.INNER);
				Join<RepairRequest, User> reportedByJoin = root.join("reportedBy", JoinType.LEFT);
				SpecUtils.addLikeAny(
						predicates, cb, search,
						root.get("description"),
						roomJoin.get("roomNumber"),
						root.get("repairerName"),
						reportedByJoin.get("fullName")
				);
			}
			return SpecUtils.toPredicate(cb, predicates);
		};

		Page<RepairRequest> page = repairRepository.findAll(spec, pageable);
		return PageResponse.from(page, this::toDto);
	}

	@Transactional(readOnly = true)
	public RepairSummaryDto getSummary(String monthParam) {
		YearMonth targetMonth = resolveMonth(monthParam);
		LocalDate startDate = targetMonth.atDay(1);
		LocalDate endDate = targetMonth.atEndOfMonth();

		long pendingApprovalsCount = repairRepository.countByStatus(RepairStatus.PENDING_APPROVAL);
		long openRequestsCount = repairRepository.countByStatusIn(RepairStatus.OPEN_STATUSES);
		long urgentPendingCount = repairRepository.countByStatusAndPriority(
				RepairStatus.PENDING_APPROVAL,
				RepairPriority.URGENT
		);
		BigDecimal monthlyCost = MoneyUtils.scale(
				repairRepository.sumActualCostByStatusAndResolvedDateBetween(
						RepairStatus.DONE,
						startDate,
						endDate
				)
		);
		BigDecimal autoApproveLimit = MoneyUtils.scale(appSettingService.getRepairAutoApproveLimit());
		BigDecimal caretakerOverrunPercent = getCaretakerOverrunPercent();

		return new RepairSummaryDto(
				pendingApprovalsCount,
				openRequestsCount,
				monthlyCost,
				targetMonth.toString(),
				autoApproveLimit,
				urgentPendingCount,
				caretakerOverrunPercent
		);
	}

	private BigDecimal getCaretakerOverrunPercent() {
		BigDecimal configured = appSettingService.getRepairCaretakerOverrunPercent();
		return configured != null ? MoneyUtils.scale(configured) : DEFAULT_CARETAKER_OVERRUN_PERCENT;
	}

	@Transactional(readOnly = true)
	public List<RepairDto> listPendingApprovals() {
		return repairRepository.findPendingApprovalsOrdered()
				.stream()
				.map(this::toDto)
				.toList();
	}

	@Transactional(readOnly = true)
	public RepairDto getRepair(Long id) {
		return toDto(findOrThrow(id));
	}

	@Transactional
	public RepairDto createRepair(CreateRepairRequest request, User actor) {
		User effectiveActor = resolveActor(actor);
		BigDecimal estimatedCost = validatePositiveCost(
				request.estimatedCost(),
				"INVALID_ESTIMATED_COST",
				"Estimated cost must be greater than ₱0.00."
		);
		String description = validateDescription(request.description());
		LocalDate today = LocalDate.now(clock);
		LocalDate reportedDate = request.reportedDate() != null ? request.reportedDate() : today;
		validateReportedDate(reportedDate, today);

		// Vacant (AVAILABLE) and UNAVAILABLE rooms are allowed.
		Room room = ResourceNotFoundException.requireFound(roomRepository.findByIdForUpdate(request.roomId()), "Room", request.roomId());

		ensureNoDuplicateOpenCategory(room, request.category(), null);

		BigDecimal autoApproveLimit = MoneyUtils.scale(appSettingService.getRepairAutoApproveLimit());
		LocalDateTime nowLocal = LocalDateTime.now(clock);
		Instant nowInstant = clock.instant();

		RepairRequest repair = new RepairRequest();
		repair.setRoom(room);
		repair.setCategory(request.category());
		repair.setDescription(description);
		repair.setPriority(request.priority());
		repair.setEstimatedCost(estimatedCost);
		repair.setReportedDate(reportedDate);
		repair.setReportedBy(effectiveActor);
		repair.setResubmissionCount(0);
		repair.setCreatedAt(nowInstant);
		repair.setUpdatedAt(nowInstant);

		List<RepairHistoryEntry> history = new ArrayList<>();
		if (estimatedCost.compareTo(autoApproveLimit) <= 0) {
			repair.setStatus(RepairStatus.APPROVED);
			repair.setAutoApproved(true);
			repair.setApprovedBy(null);
			repair.setApprovedAt(nowLocal);

			history.add(historyEntry(
					"CREATED",
					nowLocal,
					effectiveActor,
					"Repair request created.",
					estimatedCost,
					null,
					request.priority(),
					request.category()
			));
			history.add(historyEntry(
					"AUTO_APPROVED",
					nowLocal,
					effectiveActor,
					"Auto-approved (estimated cost " + MoneyUtils.formatPeso(estimatedCost)
							+ " is within the " + MoneyUtils.formatPeso(autoApproveLimit) + " limit).",
					estimatedCost,
					null,
					request.priority(),
					request.category()
			));
		} else {
			repair.setStatus(RepairStatus.PENDING_APPROVAL);
			repair.setAutoApproved(false);
			repair.setApprovedBy(null);
			repair.setApprovedAt(null);

			history.add(historyEntry(
					"CREATED",
					nowLocal,
					effectiveActor,
					"Submitted for Landlord approval (estimated cost " + MoneyUtils.formatPeso(estimatedCost)
							+ " exceeds " + MoneyUtils.formatPeso(autoApproveLimit) + " auto-approve limit).",
					estimatedCost,
					null,
					request.priority(),
					request.category()
			));
		}

		repair.setHistoryJson(serializeHistory(history));
		RepairRequest saved = repairRepository.save(repair);
		return toDto(saved);
	}

	@Transactional
	public RepairDto updateRepair(Long id, UpdateRepairRequest request, User actor) {
		User effectiveActor = resolveActor(actor);
		RepairRequest repair = findOrThrowForUpdate(id);
		requireCanModifyRepair(repair, effectiveActor);

		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only pending approval repair requests can be edited."
			);
		}

		BigDecimal estimatedCost = validatePositiveCost(
				request.estimatedCost(),
				"INVALID_ESTIMATED_COST",
				"Estimated cost must be greater than ₱0.00."
		);
		String description = validateDescription(request.description());

		LocalDate today = LocalDate.now(clock);
		LocalDate reportedDate = request.reportedDate() != null ? request.reportedDate() : repair.getReportedDate();
		validateReportedDate(reportedDate, today);

		Room targetRoom = ResourceNotFoundException.requireFound(roomRepository.findByIdForUpdate(request.roomId()), "Room", request.roomId());

		ensureNoDuplicateOpenCategory(targetRoom, request.category(), repair.getId());

		repair.setRoom(targetRoom);
		repair.setCategory(request.category());
		repair.setDescription(description);
		repair.setPriority(request.priority());
		repair.setEstimatedCost(estimatedCost);
		repair.setReportedDate(reportedDate);

		LocalDateTime nowLocal = LocalDateTime.now(clock);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"EDITED",
				nowLocal,
				effectiveActor,
				"Pending repair request updated.",
				estimatedCost,
				null,
				request.priority(),
				request.category()
		));

		BigDecimal autoApproveLimit = MoneyUtils.scale(appSettingService.getRepairAutoApproveLimit());
		if (estimatedCost.compareTo(autoApproveLimit) <= 0) {
			repair.setStatus(RepairStatus.APPROVED);
			repair.setAutoApproved(true);
			repair.setApprovedBy(null);
			repair.setApprovedAt(nowLocal);
			history.add(historyEntry(
					"AUTO_APPROVED",
					nowLocal,
					effectiveActor,
					"Auto-approved after edit (estimated cost " + MoneyUtils.formatPeso(estimatedCost)
							+ " is within the " + MoneyUtils.formatPeso(autoApproveLimit) + " limit).",
					estimatedCost,
					null,
					request.priority(),
					request.category()
			));
		} else {
			repair.setStatus(RepairStatus.PENDING_APPROVAL);
			repair.setAutoApproved(false);
		}

		repair.setHistoryJson(serializeHistory(history));
		RepairRequest saved = repairRepository.save(repair);
		return toDto(saved);
	}

	@Transactional
	public RepairDto resubmitRepair(Long id, ResubmitRepairRequest request, User actor) {
		User effectiveActor = resolveActor(actor);
		RepairRequest repair = findOrThrowForUpdate(id);
		requireCanModifyRepair(repair, effectiveActor);

		if (repair.getStatus() != RepairStatus.REJECTED) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only rejected repair requests can be resubmitted."
			);
		}

		Long targetRoomId = (request != null && request.roomId() != null)
				? request.roomId()
				: repair.getRoom().getId();
		Room targetRoom = ResourceNotFoundException.requireFound(
				roomRepository.findByIdForUpdate(targetRoomId), "Room", targetRoomId
		);

		RepairCategory targetCategory = (request != null && request.category() != null)
				? request.category()
				: repair.getCategory();

		RepairPriority targetPriority = (request != null && request.priority() != null)
				? request.priority()
				: repair.getPriority();

		String targetDescription = repair.getDescription();
		if (request != null && request.description() != null) {
			targetDescription = validateDescription(request.description());
		}

		BigDecimal rawEstimated = (request != null && request.estimatedCost() != null)
				? request.estimatedCost()
				: repair.getEstimatedCost();
		BigDecimal estimatedCost = validatePositiveCost(
				rawEstimated,
				"INVALID_ESTIMATED_COST",
				"Estimated cost must be greater than ₱0.00."
		);

		LocalDate today = LocalDate.now(clock);
		LocalDate targetReportedDate = (request != null && request.reportedDate() != null)
				? request.reportedDate()
				: repair.getReportedDate();
		validateReportedDate(targetReportedDate, today);

		ensureNoDuplicateOpenCategory(targetRoom, targetCategory, repair.getId());

		// Ensure prior rejection is preserved in historyJson before clearing active rejection fields
		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		ensureRejectionRecordedInHistory(repair, history);

		LocalDateTime nowLocal = LocalDateTime.now(clock);
		repair.setRoom(targetRoom);
		repair.setCategory(targetCategory);
		repair.setDescription(targetDescription);
		repair.setPriority(targetPriority);
		repair.setEstimatedCost(estimatedCost);
		repair.setReportedDate(targetReportedDate);
		repair.setResubmissionCount(repair.getResubmissionCount() + 1);
		repair.setRejectionReason(null);
		repair.setRejectedBy(null);
		repair.setRejectedAt(null);
		repair.setUpdatedAt(clock.instant());

		history.add(historyEntry(
				"RESUBMITTED",
				nowLocal,
				effectiveActor,
				"Resubmitted repair request (attempt #" + repair.getResubmissionCount() + ").",
				estimatedCost,
				null,
				targetPriority,
				targetCategory
		));

		// Resubmitted rejected repairs always require Landlord review rather than auto-approval
		repair.setStatus(RepairStatus.PENDING_APPROVAL);
		repair.setAutoApproved(false);
		repair.setApprovedBy(null);
		repair.setApprovedAt(null);

		repair.setHistoryJson(serializeHistory(history));
		RepairRequest saved = repairRepository.save(repair);
		return toDto(saved);
	}

	@Transactional
	public RepairDto approveRepair(Long id, User actor) {
		User effectiveActor = requireLandlord(resolveActor(actor));
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only pending approval repair requests can be approved."
			);
		}

		Map<String, Object> oldValues = snapshot(repair);
		LocalDateTime nowLocal = LocalDateTime.now(clock);

		repair.setStatus(RepairStatus.APPROVED);
		repair.setAutoApproved(false);
		repair.setApprovedBy(effectiveActor);
		repair.setApprovedAt(nowLocal);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"APPROVED",
				nowLocal,
				effectiveActor,
				"Approved by Landlord.",
				repair.getEstimatedCost(),
				repair.getActualCost(),
				repair.getPriority(),
				repair.getCategory()
		));
		repair.setHistoryJson(serializeHistory(history));

		RepairRequest saved = repairRepository.save(repair);
		auditService.record(
				effectiveActor,
				AuditAction.REPAIR_APPROVE,
				AuditEntityType.REPAIR,
				saved.getId(),
				"Approved " + saved.getCategory().getDisplayName() + " repair request for Room "
						+ saved.getRoom().getRoomNumber() + " (" + MoneyUtils.formatPeso(saved.getEstimatedCost()) + ")",
				oldValues,
				snapshot(saved)
		);
		return toDto(saved);
	}

	@Transactional
	public RepairDto rejectRepair(Long id, RejectRepairRequest request, User actor) {
		User effectiveActor = requireLandlord(resolveActor(actor));
		if (request == null || request.reason() == null || request.reason().isBlank()) {
			throw BusinessRuleException.unprocessable(
					"REJECTION_REASON_REQUIRED",
					"A rejection reason is required."
			);
		}
		String reason = request.reason().trim();
		if (reason.length() < MIN_REASON_LENGTH || !NameNormalizer.containsLetter(reason)) {
			throw BusinessRuleException.unprocessable(
					"REJECTION_REASON_TOO_SHORT",
					"Please enter a clear reason (at least " + MIN_REASON_LENGTH + " characters)."
			);
		}
		if (reason.length() > 1000) {
			throw BusinessRuleException.unprocessable(
					"REJECTION_REASON_TOO_LONG",
					"Rejection reason must be at most 1000 characters."
			);
		}

		RepairRequest repair = findOrThrowForUpdate(id);
		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only pending approval repair requests can be rejected."
			);
		}

		Map<String, Object> oldValues = snapshot(repair);
		LocalDateTime nowLocal = LocalDateTime.now(clock);

		repair.setStatus(RepairStatus.REJECTED);
		repair.setRejectionReason(reason);
		repair.setRejectedBy(effectiveActor);
		repair.setRejectedAt(nowLocal);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"REJECTED",
				nowLocal,
				effectiveActor,
				reason,
				repair.getEstimatedCost(),
				repair.getActualCost(),
				repair.getPriority(),
				repair.getCategory()
		));
		repair.setHistoryJson(serializeHistory(history));

		RepairRequest saved = repairRepository.save(repair);
		auditService.record(
				effectiveActor,
				AuditAction.REPAIR_REJECT,
				AuditEntityType.REPAIR,
				saved.getId(),
				"Rejected " + saved.getCategory().getDisplayName() + " repair request for Room "
						+ saved.getRoom().getRoomNumber() + ": " + reason,
				oldValues,
				snapshot(saved)
		);
		return toDto(saved);
	}

	@Transactional
	public RepairDto cancelRepair(Long id, CancelRepairRequest request, User actor) {
		User effectiveActor = requireLandlord(resolveActor(actor));
		if (request == null || request.reason() == null || request.reason().isBlank()) {
			throw BusinessRuleException.unprocessable(
					"CANCEL_REASON_REQUIRED",
					"A cancellation reason is required."
			);
		}
		String reason = request.reason().trim();
		if (reason.length() < MIN_REASON_LENGTH || !NameNormalizer.containsLetter(reason)) {
			throw BusinessRuleException.unprocessable(
					"CANCEL_REASON_TOO_SHORT",
					"Please enter a clear reason (at least " + MIN_REASON_LENGTH + " characters)."
			);
		}
		if (reason.length() > 1000) {
			throw BusinessRuleException.unprocessable(
					"CANCEL_REASON_TOO_LONG",
					"Cancellation reason must be at most 1000 characters."
			);
		}

		RepairRequest repair = findOrThrowForUpdate(id);
		if (repair.getStatus() != RepairStatus.APPROVED && repair.getStatus() != RepairStatus.IN_PROGRESS) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only approved or in-progress repair requests can be cancelled."
			);
		}

		Map<String, Object> oldValues = snapshot(repair);
		LocalDateTime nowLocal = LocalDateTime.now(clock);

		repair.setStatus(RepairStatus.CANCELLED);
		repair.setCancelReason(reason);
		repair.setCancelledBy(effectiveActor);
		repair.setCancelledAt(nowLocal);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"CANCELLED",
				nowLocal,
				effectiveActor,
				reason,
				repair.getEstimatedCost(),
				repair.getActualCost(),
				repair.getPriority(),
				repair.getCategory()
		));
		repair.setHistoryJson(serializeHistory(history));

		RepairRequest saved = repairRepository.save(repair);
		auditService.record(
				effectiveActor,
				AuditAction.REPAIR_CANCEL,
				AuditEntityType.REPAIR,
				saved.getId(),
				"Cancelled " + saved.getCategory().getDisplayName() + " repair request for Room "
						+ saved.getRoom().getRoomNumber() + ": " + reason,
				oldValues,
				snapshot(saved)
		);
		return toDto(saved);
	}

	@Transactional
	public void deleteRepair(Long id, User actor) {
		User effectiveActor = requireLandlord(resolveActor(actor));
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"REPAIR_DELETE_NOT_ALLOWED",
					"Only pending approval repair requests can be deleted."
			);
		}

		Long repairId = repair.getId();
		String roomNumber = repair.getRoom().getRoomNumber();
		String categoryLabel = repair.getCategory().getDisplayName();
		Map<String, Object> oldValues = snapshot(repair);

		repairRepository.delete(repair);
		auditService.record(
				effectiveActor,
				AuditAction.REPAIR_DELETE,
				AuditEntityType.REPAIR,
				repairId,
				"Deleted pending " + categoryLabel + " repair request for Room " + roomNumber,
				oldValues,
				null
		);
	}

	@Transactional
	public RepairDto dispatchRepair(Long id, DispatchRepairRequest request, User actor) {
		User effectiveActor = resolveActor(actor);
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.APPROVED) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only approved repair requests can be dispatched."
			);
		}
		if (request == null || request.repairerName() == null || request.repairerName().isBlank()) {
			throw BusinessRuleException.unprocessable(
					"REPAIRER_NAME_REQUIRED",
					"Repairer name is required."
			);
		}
		String repairerName = request.repairerName().trim();
		if (repairerName.length() < MIN_REPAIRER_NAME_LENGTH || !NameNormalizer.containsLetter(repairerName)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIRER_NAME",
					"Repairer name must be at least " + MIN_REPAIRER_NAME_LENGTH + " characters and contain letters."
			);
		}
		if (repairerName.length() > 150) {
			throw BusinessRuleException.unprocessable(
					"REPAIRER_NAME_TOO_LONG",
					"Repairer name must be at most 150 characters."
			);
		}
		String normalizedContact = PhoneNormalizer.normalizeAndValidate(
				request.repairerContact(),
				"Repairer contact number"
		);

		LocalDateTime nowLocal = LocalDateTime.now(clock);
		repair.setRepairerName(repairerName);
		repair.setRepairerContact(normalizedContact);
		repair.setDispatchedAt(nowLocal);
		repair.setStatus(RepairStatus.IN_PROGRESS);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"DISPATCHED",
				nowLocal,
				effectiveActor,
				"Dispatched to " + repairerName + " (" + normalizedContact + ").",
				repair.getEstimatedCost(),
				repair.getActualCost(),
				repair.getPriority(),
				repair.getCategory()
		));
		repair.setHistoryJson(serializeHistory(history));

		RepairRequest saved = repairRepository.save(repair);
		return toDto(saved);
	}

	@Transactional
	public RepairDto completeRepair(Long id, CompleteRepairRequest request, User actor) {
		User effectiveActor = resolveActor(actor);
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.IN_PROGRESS) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only in-progress repair requests can be marked as done."
			);
		}
		if (request == null) {
			throw BusinessRuleException.badRequest("INVALID_REQUEST", "Actual cost and resolved date are required.");
		}

		BigDecimal actualCost = validatePositiveCost(
				request.actualCost(),
				"INVALID_ACTUAL_COST",
				"Actual cost must be greater than ₱0.00."
		);

		LocalDate resolvedDate = request.resolvedDate();
		if (resolvedDate == null) {
			throw BusinessRuleException.unprocessable(
					"RESOLVED_DATE_REQUIRED",
					"Resolved date is required."
			);
		}
		LocalDate today = LocalDate.now(clock);
		if (resolvedDate.isBefore(repair.getReportedDate())) {
			throw BusinessRuleException.unprocessable(
					"INVALID_RESOLVED_DATE",
					"Resolved date cannot be earlier than the reported date (" + repair.getReportedDate() + ")."
			);
		}
		if (resolvedDate.isAfter(today)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_RESOLVED_DATE",
					"Resolved date cannot be in the future."
			);
		}

		BigDecimal overrunPercent = getCaretakerOverrunPercent();
		BigDecimal overrunMultiplier = BigDecimal.ONE.add(
				overrunPercent.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)
		);
		BigDecimal maxCaretakerCost = MoneyUtils.scale(repair.getEstimatedCost().multiply(overrunMultiplier));
		if (effectiveActor.getRole() != Role.LANDLORD && actualCost.compareTo(maxCaretakerCost) > 0) {
			String pctLabel = overrunPercent.stripTrailingZeros().toPlainString();
			throw BusinessRuleException.forbidden(
					"COST_OVERRUN_LANDLORD_REQUIRED",
					"Actual cost exceeds the estimate by more than " + pctLabel + "%. Only the Landlord can complete this repair."
			);
		}

		LocalDateTime nowLocal = LocalDateTime.now(clock);
		repair.setActualCost(actualCost);
		repair.setResolvedDate(resolvedDate);
		repair.setCompletedBy(effectiveActor);
		repair.setCompletedAt(nowLocal);
		repair.setStatus(RepairStatus.DONE);
		repair.setUpdatedAt(clock.instant());

		List<RepairHistoryEntry> history = parseHistory(repair.getHistoryJson());
		history.add(historyEntry(
				"COMPLETED",
				nowLocal,
				effectiveActor,
				"Completed with actual cost " + MoneyUtils.formatPeso(actualCost)
						+ " on " + resolvedDate + ".",
				repair.getEstimatedCost(),
				actualCost,
				repair.getPriority(),
				repair.getCategory()
		));
		repair.setHistoryJson(serializeHistory(history));

		RepairRequest saved = repairRepository.save(repair);
		return toDto(saved);
	}

	private RepairRequest findOrThrow(Long id) {
		return ResourceNotFoundException.requireFound(repairRepository.findById(id), "Repair request", id);
	}

	private RepairRequest findOrThrowForUpdate(Long id) {
		return ResourceNotFoundException.requireFound(repairRepository.findByIdForUpdate(id), "Repair request", id);
	}

	private void requireCanModifyRepair(RepairRequest repair, User actor) {
		if (actor.getRole() == Role.LANDLORD) {
			return;
		}
		User reporter = repair.getReportedBy();
		if (reporter == null || !reporter.getId().equals(actor.getId())) {
			throw BusinessRuleException.forbidden(
					"FORBIDDEN",
					"Only the Landlord or the user who reported this repair can modify it."
			);
		}
	}

	private User resolveActor(User actor) {
		return actor != null ? actor : SecurityUtils.currentUser();
	}

	private User requireLandlord(User actor) {
		if (actor.getRole() != Role.LANDLORD) {
			throw BusinessRuleException.forbidden(
					"FORBIDDEN",
					"You do not have permission to perform this action."
			);
		}
		return actor;
	}

	private BigDecimal validatePositiveCost(BigDecimal value, String code, String message) {
		if (!MoneyUtils.isPositive(value)) {
			throw BusinessRuleException.unprocessable(code, message);
		}
		BigDecimal scaled = MoneyUtils.scale(value);
		if (scaled.compareTo(MAX_REPAIR_COST) > 0) {
			throw BusinessRuleException.unprocessable(code, "Cost cannot exceed ₱1,000,000.00.");
		}
		return scaled;
	}

	private String validateDescription(String raw) {
		if (raw == null || raw.isBlank()) {
			throw BusinessRuleException.unprocessable("INVALID_DESCRIPTION", "Description is required.");
		}
		String trimmed = raw.trim();
		if (trimmed.length() > 2000) {
			throw BusinessRuleException.unprocessable("INVALID_DESCRIPTION", "Description must be at most 2000 characters.");
		}
		if (trimmed.length() < MIN_DESCRIPTION_LENGTH || !NameNormalizer.containsLetter(trimmed)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_DESCRIPTION",
					"Description must be at least " + MIN_DESCRIPTION_LENGTH + " characters and describe the issue."
			);
		}
		return trimmed;
	}

	private void validateReportedDate(LocalDate reportedDate, LocalDate today) {
		if (reportedDate == null || reportedDate.isAfter(today)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPORTED_DATE",
					"Reported date cannot be in the future."
			);
		}
		if (reportedDate.isBefore(MIN_REPORTED_DATE)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPORTED_DATE",
					"Reported date cannot be earlier than " + MIN_REPORTED_DATE + "."
			);
		}
	}

	private void ensureNoDuplicateOpenCategory(Room room, RepairCategory category, Long excludeRepairId) {
		boolean exists = excludeRepairId == null
				? repairRepository.existsByRoomIdAndCategoryAndStatusIn(
						room.getId(), category, RepairStatus.OPEN_STATUSES)
				: repairRepository.existsByRoomIdAndCategoryAndStatusInAndIdNot(
						room.getId(), category, RepairStatus.OPEN_STATUSES, excludeRepairId);

		if (exists) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_OPEN_REPAIR",
					"Room " + room.getRoomNumber() + " already has an open "
							+ category.getDisplayName() + " repair request."
			);
		}
	}

	private YearMonth resolveMonth(String monthParam) {
		if (monthParam == null || monthParam.isBlank()) {
			return YearMonth.now(clock);
		}
		try {
			return YearMonth.parse(monthParam.trim());
		} catch (DateTimeParseException ex) {
			throw BusinessRuleException.badRequest(
					"INVALID_MONTH",
					"Month must be in YYYY-MM format (e.g. 2026-04)."
			);
		}
	}

	private void ensureRejectionRecordedInHistory(RepairRequest repair, List<RepairHistoryEntry> history) {
		if (repair.getRejectionReason() == null || repair.getRejectionReason().isBlank()) {
			return;
		}
		boolean alreadyRecorded = !history.isEmpty()
				&& "REJECTED".equals(history.get(history.size() - 1).event());
		if (!alreadyRecorded) {
			User rejectedBy = repair.getRejectedBy();
			LocalDateTime rejectedAt = repair.getRejectedAt() != null
					? repair.getRejectedAt()
					: LocalDateTime.now(clock);
			history.add(historyEntry(
					"REJECTED",
					rejectedAt,
					rejectedBy,
					repair.getRejectionReason(),
					repair.getEstimatedCost(),
					repair.getActualCost(),
					repair.getPriority(),
					repair.getCategory()
			));
		}
	}

	private RepairHistoryEntry historyEntry(
			String event,
			LocalDateTime timestamp,
			User actor,
			String note,
			BigDecimal estimatedCost,
			BigDecimal actualCost,
			RepairPriority priority,
			RepairCategory category
	) {
		return new RepairHistoryEntry(
				event,
				timestamp != null ? timestamp.toString() : null,
				actor != null ? actor.getId() : null,
				actor != null ? actor.getFullName() : null,
				actor != null && actor.getRole() != null ? actor.getRole().name() : null,
				note,
				estimatedCost != null ? MoneyUtils.scale(estimatedCost) : null,
				actualCost != null ? MoneyUtils.scale(actualCost) : null,
				priority != null ? priority.name() : null,
				category != null ? category.name() : null
		);
	}

	private List<RepairHistoryEntry> parseHistory(String historyJson) {
		if (historyJson == null || historyJson.isBlank()) {
			return new ArrayList<>();
		}
		try {
			RepairHistoryEntry[] entries = objectMapper.readValue(historyJson, RepairHistoryEntry[].class);
			return entries != null ? new ArrayList<>(Arrays.asList(entries)) : new ArrayList<>();
		} catch (RuntimeException ex) {
			log.warn("Failed to parse repair history JSON; starting with empty history list: {}", ex.getMessage());
			return new ArrayList<>();
		}
	}

	private String serializeHistory(List<RepairHistoryEntry> history) {
		return objectMapper.writeValueAsString(history);
	}

	private RepairDto toDto(RepairRequest repair) {
		return RepairDto.from(repair, parseHistory(repair.getHistoryJson()));
	}

	private Map<String, Object> snapshot(RepairRequest repair) {
		return AuditMapBuilder.of()
				.put("id", repair.getId())
				.put("roomId", repair.getRoom() != null ? repair.getRoom().getId() : null)
				.put("roomNumber", repair.getRoom() != null ? repair.getRoom().getRoomNumber() : null)
				.put("category", repair.getCategory() != null ? repair.getCategory().name() : null)
				.put("description", repair.getDescription())
				.put("priority", repair.getPriority() != null ? repair.getPriority().name() : null)
				.put("estimatedCost", repair.getEstimatedCost())
				.put("actualCost", repair.getActualCost())
				.put("status", repair.getStatus() != null ? repair.getStatus().name() : null)
				.put("reportedDate", repair.getReportedDate() != null ? repair.getReportedDate().toString() : null)
				.put("autoApproved", repair.isAutoApproved())
				.put("rejectionReason", repair.getRejectionReason())
				.put("cancelReason", repair.getCancelReason())
				.put("repairerName", repair.getRepairerName())
				.put("repairerContact", repair.getRepairerContact())
				.put("resolvedDate", repair.getResolvedDate() != null ? repair.getResolvedDate().toString() : null)
				.put("resubmissionCount", repair.getResubmissionCount())
				.build();
	}
}
