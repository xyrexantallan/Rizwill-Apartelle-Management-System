package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.CompleteRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.DispatchRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RejectRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RepairDto;
import com.rizwill.rizwill_apartelle.Dto.RepairSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateRepairRequest;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.RepairCategory;
import com.rizwill.rizwill_apartelle.Enum.RepairPriority;
import com.rizwill.rizwill_apartelle.Enum.RepairStatus;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepairService {

	public static final BigDecimal MAX_REPAIR_COST = new BigDecimal("1000000.00");
	private static final BigDecimal DEFAULT_AUTO_APPROVE_LIMIT = new BigDecimal("500.00");
	private static final BigDecimal DEFAULT_CARETAKER_OVERRUN_PERCENT = new BigDecimal("20.00");
	private static final LocalDate MIN_REPORTED_DATE = LocalDate.of(2015, 1, 1);
	private static final int MIN_DESCRIPTION_LENGTH = 5;
	private static final int MIN_REASON_LENGTH = 5;
	private static final int MIN_REPAIRER_NAME_LENGTH = 2;

	private final RepairRequestRepository repairRepository;
	private final RoomRepository roomRepository;
	private final AppProperties appProperties;
	private final Clock clock;

	public RepairService(
			RepairRequestRepository repairRepository,
			RoomRepository roomRepository,
			AppProperties appProperties,
			Clock clock
	) {
		this.repairRepository = repairRepository;
		this.roomRepository = roomRepository;
		this.appProperties = appProperties;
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
		return PageResponse.from(page, RepairDto::from);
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
		BigDecimal autoApproveLimit = getAutoApproveLimit();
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

	private BigDecimal getAutoApproveLimit() {
		BigDecimal configured = appProperties.getRepair().getAutoApproveLimit();
		return configured != null ? MoneyUtils.scale(configured) : DEFAULT_AUTO_APPROVE_LIMIT;
	}

	private BigDecimal getCaretakerOverrunPercent() {
		BigDecimal configured = appProperties.getRepair().getCaretakerOverrunPercent();
		return configured != null ? MoneyUtils.scale(configured) : DEFAULT_CARETAKER_OVERRUN_PERCENT;
	}

	@Transactional(readOnly = true)
	public List<RepairDto> listPendingApprovals() {
		return repairRepository.findPendingApprovalsOrdered()
				.stream()
				.map(RepairDto::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public RepairDto getRepair(Long id) {
		return RepairDto.from(findOrThrow(id));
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

		Room room = ResourceNotFoundException.requireFound(roomRepository.findByIdForUpdate(request.roomId()), "Room", request.roomId());

		ensureNoDuplicateOpenCategory(room, request.category(), null);

		BigDecimal autoApproveLimit = getAutoApproveLimit();

		RepairRequest repair = new RepairRequest();
		repair.setRoom(room);
		repair.setCategory(request.category());
		repair.setDescription(description);
		repair.setPriority(request.priority());
		repair.setEstimatedCost(estimatedCost);
		repair.setReportedDate(reportedDate);
		repair.setReportedBy(effectiveActor);
		repair.setStatus(estimatedCost.compareTo(autoApproveLimit) <= 0
				? RepairStatus.APPROVED
				: RepairStatus.PENDING_APPROVAL);

		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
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

		BigDecimal autoApproveLimit = getAutoApproveLimit();
		repair.setStatus(estimatedCost.compareTo(autoApproveLimit) <= 0
				? RepairStatus.APPROVED
				: RepairStatus.PENDING_APPROVAL);

		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
	}

	@Transactional
	public RepairDto approveRepair(Long id, User actor) {
		requireLandlord(resolveActor(actor));
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"INVALID_REPAIR_STATUS",
					"Only pending approval repair requests can be approved."
			);
		}

		repair.setStatus(RepairStatus.APPROVED);
		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
	}

	@Transactional
	public RepairDto rejectRepair(Long id, RejectRepairRequest request, User actor) {
		requireLandlord(resolveActor(actor));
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

		repair.setStatus(RepairStatus.REJECTED);
		repair.setRemarks(reason);
		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
	}

	@Transactional
	public void deleteRepair(Long id, User actor) {
		requireLandlord(resolveActor(actor));
		RepairRequest repair = findOrThrowForUpdate(id);

		if (repair.getStatus() != RepairStatus.PENDING_APPROVAL) {
			throw BusinessRuleException.unprocessable(
					"REPAIR_DELETE_NOT_ALLOWED",
					"Only pending approval repair requests can be deleted."
			);
		}

		repairRepository.delete(repair);
	}

	@Transactional
	public RepairDto dispatchRepair(Long id, DispatchRepairRequest request, User actor) {
		resolveActor(actor);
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

		repair.setRepairerName(repairerName);
		repair.setRepairerContact(normalizedContact);
		repair.setStatus(RepairStatus.IN_PROGRESS);

		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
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

		repair.setActualCost(actualCost);
		repair.setResolvedDate(resolvedDate);
		if (request.remarks() != null && !request.remarks().isBlank()) {
			repair.setRemarks(request.remarks().trim());
		}
		repair.setStatus(RepairStatus.DONE);

		RepairRequest saved = repairRepository.save(repair);
		return RepairDto.from(saved);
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
}
