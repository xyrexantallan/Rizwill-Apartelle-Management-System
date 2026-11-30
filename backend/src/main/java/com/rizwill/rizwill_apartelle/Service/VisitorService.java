package com.rizwill.rizwill_apartelle.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.rizwill.rizwill_apartelle.Common.AuditMapBuilder;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Dto.BlocklistEntryDto;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Dto.TimeOutRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateVisitorLogRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInResponse;
import com.rizwill.rizwill_apartelle.Dto.VisitorDetailDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorListDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSummaryDto;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;

@Service
public class VisitorService {

	private static final int MAX_SUGGESTIONS = 10;
	private static final long FUTURE_TIMEOUT_GRACE_MINUTES = 2L;

	private final VisitorLogRepository visitorLogRepository;
	private final BlocklistService blocklistService;
	private final TenantRepository tenantRepository;
	private final AuditService auditService;
	private final Clock clock;

	public VisitorService(
			VisitorLogRepository visitorLogRepository,
			BlocklistService blocklistService,
			TenantRepository tenantRepository,
			AuditService auditService,
			Clock clock
	) {
		this.visitorLogRepository = visitorLogRepository;
		this.blocklistService = blocklistService;
		this.tenantRepository = tenantRepository;
		this.auditService = auditService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<VisitorSuggestionDto> suggestVisitors(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		String trimmed = query.trim();
		String rawPattern = SpecUtils.likePattern(trimmed);
		String normQ = NameNormalizer.normalize(trimmed);
		String normPattern = normQ.isEmpty() ? null : "%" + SpecUtils.escapeLike(normQ) + "%";
		String phoneQ = PhoneNormalizer.normalize(trimmed);
		String phonePattern = (phoneQ == null || phoneQ.isEmpty()) ? null : "%" + SpecUtils.escapeLike(phoneQ) + "%";

		List<VisitorLog> matches = visitorLogRepository.findMatchingForSuggestions(
				rawPattern, normPattern, phonePattern, PageRequest.of(0, 50)
		);
		Map<String, VisitorLog> distinct = new LinkedHashMap<>();
		for (VisitorLog log : matches) {
			String key = log.getNormalizedName() + "|" + (log.getContactNumber() != null ? log.getContactNumber() : "");
			distinct.putIfAbsent(key, log);
			if (distinct.size() >= MAX_SUGGESTIONS) {
				break;
			}
		}

		List<VisitorSuggestionDto> result = new ArrayList<>(distinct.size());
		for (VisitorLog latest : distinct.values()) {
			String latestPhone = latest.getContactNumber();
			boolean hasLatestPhone = latestPhone != null && !latestPhone.isBlank();
			String phoneForCount = (hasLatestPhone && PhoneNormalizer.isValidPhMobile(latestPhone))
					? latestPhone
					: null;
			long deniedCount = visitorLogRepository.countByStatusAndNormalizedNameOrContactNumber(
					VisitorEntryStatus.DENIED,
					latest.getNormalizedName(),
					phoneForCount
			);
			result.add(new VisitorSuggestionDto(
					latest.getVisitorName(),
					latestPhone,
					hasLatestPhone ? PhoneNormalizer.maskPhone(latestPhone) : null,
					latest.getTimeIn(),
					deniedCount
			));
		}
		return result;
	}

	@Transactional(readOnly = true)
	public VisitorSummaryDto getSummary() {
		LocalDate todayPh = LocalDate.now(clock);
		LocalDateTime todayStart = todayPh.atStartOfDay();
		LocalDateTime tomorrowStart = todayPh.plusDays(1).atStartOfDay();

		long visitorsToday = visitorLogRepository.countByStatusAndTimeInGreaterThanEqualAndTimeInLessThan(
				VisitorEntryStatus.ALLOWED,
				todayStart,
				tomorrowStart
		);
		long deniedToday = visitorLogRepository.countByStatusAndTimeInGreaterThanEqualAndTimeInLessThan(
				VisitorEntryStatus.DENIED,
				todayStart,
				tomorrowStart
		);
		long currentlyInside = visitorLogRepository.countByStatusAndTimeOutIsNull(VisitorEntryStatus.ALLOWED);
		long previousDayOpenCount = visitorLogRepository.countByStatusAndTimeOutIsNullAndTimeInBefore(
				VisitorEntryStatus.ALLOWED,
				todayStart
		);

		return new VisitorSummaryDto(visitorsToday, deniedToday, currentlyInside, previousDayOpenCount);
	}

	@Transactional(readOnly = true)
	public PageResponse<VisitorListDto> listVisitors(
			LocalDate dateFrom,
			LocalDate dateTo,
			Long tenantId,
			String nameOrSearch,
			Boolean currentlyInside,
			Boolean denied,
			Boolean deniedByName,
			Pageable pageable
	) {
		SpecUtils.validateDateRange(dateFrom, dateTo);
		Specification<VisitorLog> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			SpecUtils.addLocalDateTimeRange(predicates, cb, root.get("timeIn"), dateFrom, dateTo);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("tenant").get("id"), tenantId);
			if (nameOrSearch != null && !nameOrSearch.isBlank()) {
				String trimmed = nameOrSearch.trim();
				String rawPattern = SpecUtils.likePattern(trimmed);
				String normName = NameNormalizer.normalize(trimmed);
				String normPhone = PhoneNormalizer.normalize(trimmed);

				List<Predicate> orPredicates = new ArrayList<>();
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("visitorName"), rawPattern));
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("purpose"), rawPattern));
				orPredicates.add(SpecUtils.likePattern(cb, root.get("contactNumber"), rawPattern));
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("tenant").get("fullName"), rawPattern));
				if (!normName.isEmpty()) {
					orPredicates.add(SpecUtils.likePattern(cb, root.get("normalizedName"), "%" + SpecUtils.escapeLike(normName) + "%"));
				}
				if (normPhone != null && !normPhone.isEmpty()) {
					orPredicates.add(SpecUtils.likePattern(cb, root.get("contactNumber"), "%" + SpecUtils.escapeLike(normPhone) + "%"));
				}
				predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
			}
			if (Boolean.TRUE.equals(currentlyInside)) {
				predicates.add(cb.equal(root.get("status"), VisitorEntryStatus.ALLOWED));
				predicates.add(cb.isNull(root.get("timeOut")));
			} else if (Boolean.FALSE.equals(currentlyInside)) {
				predicates.add(cb.or(
						cb.notEqual(root.get("status"), VisitorEntryStatus.ALLOWED),
						cb.isNotNull(root.get("timeOut"))
				));
			}
			if (Boolean.TRUE.equals(denied)) {
				predicates.add(cb.equal(root.get("status"), VisitorEntryStatus.DENIED));
			} else if (Boolean.FALSE.equals(denied)) {
				predicates.add(cb.equal(root.get("status"), VisitorEntryStatus.ALLOWED));
			}
			if (Boolean.TRUE.equals(deniedByName)) {
				predicates.add(cb.equal(root.get("status"), VisitorEntryStatus.DENIED));
				predicates.add(cb.equal(root.get("matchType"), BlocklistMatchType.EXACT_NAME));
			} else if (Boolean.FALSE.equals(deniedByName)) {
				predicates.add(cb.or(
						cb.notEqual(root.get("status"), VisitorEntryStatus.DENIED),
						cb.notEqual(root.get("matchType"), BlocklistMatchType.EXACT_NAME)
				));
			}
			return SpecUtils.toPredicate(cb, predicates);
		};

		LocalDateTime nowPh = LocalDateTime.now(clock);
		LocalDate todayPh = nowPh.toLocalDate();
		Page<VisitorLog> page = visitorLogRepository.findAll(spec, pageable);
		return PageResponse.from(page, log -> toListDto(log, nowPh, todayPh));
	}

	@Transactional(readOnly = true)
	public VisitorDetailDto getVisitor(Long id) {
		VisitorLog log = ResourceNotFoundException.requireFound(visitorLogRepository.findById(id), "VisitorLog", id);
		LocalDateTime nowPh = LocalDateTime.now(clock);
		return toDetailDto(log, nowPh, nowPh.toLocalDate());
	}

	@Transactional
	public VisitorCheckInResponse checkIn(VisitorCheckInRequest request) {
		// Step 1: Tenant must exist and be ACTIVE (MOVED_OUT -> 422 DENIED, do NOT save)
		Tenant tenant = ResourceNotFoundException.requireFound(
				tenantRepository.findById(request.tenantId()), "Tenant", request.tenantId()
		);
		if (tenant.getStatus() != TenantStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"TENANT_MOVED_OUT",
					"Cannot check in a visitor for a moved-out tenant."
			);
		}

		// Step 1b: Require physical ID visual verification (without storing ID numbers)
		if (!request.idVerified()) {
			throw BusinessRuleException.unprocessable(
					"ID_VERIFICATION_REQUIRED",
					"Confirm that you visually checked a valid physical ID matching the visitor's name before recording entry."
			);
		}

		// Step 2: Standardize and validate name, purpose & optional phone
		String rawName = validateVisitorName(request.visitorName());
		String normName = NameNormalizer.normalize(rawName);
		validatePurpose(request.purpose());
		String rawPhone = request.contactNumber() == null ? "" : request.contactNumber().trim();
		boolean hasPhone = !rawPhone.isEmpty();
		String normPhone = hasPhone ? PhoneNormalizer.normalize(rawPhone) : null;
		String storedPhone = hasPhone
				? truncate(normPhone != null && !normPhone.isBlank() ? normPhone : rawPhone, 50)
				: null;

		LocalDateTime nowPh = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		User actor = SecurityUtils.currentUser();

		// Step 3: Sync expired blocklist entries
		List<BlocklistEntry> activeBlocklist = blocklistService.getActiveEntriesSynced();

		// Step 4: Exact phone match on active blocklist (when optional valid PH mobile is given) takes precedence over fake-phone heuristics
		boolean validPhMobile = hasPhone && PhoneNormalizer.isValidPhMobile(rawPhone);
		if (validPhMobile) {
			BlocklistEntry exactPhoneMatch = activeBlocklist.stream()
					.filter(e -> e.getContactNumber() != null && e.getContactNumber().equals(normPhone))
					.findFirst()
					.orElse(null);
			if (exactPhoneMatch != null) {
				String reason = "This number is on the blocklist as " + exactPhoneMatch.getFullName() + ". Entry denied.";
				VisitorLog deniedLog = buildBaseLog(rawName, normName, normPhone, request, tenant, nowPh, actor);
				deniedLog.setStatus(VisitorEntryStatus.DENIED);
				deniedLog.setMatchType(BlocklistMatchType.EXACT_PHONE);
				deniedLog.setMatchedBlocklistEntry(exactPhoneMatch);
				deniedLog.setDenialReason(reason);
				VisitorLog saved = visitorLogRepository.save(deniedLog);
				BlocklistEntryDto entryDto = blocklistService.toDto(exactPhoneMatch);
				return new VisitorCheckInResponse(
						"DENIED",
						reason,
						BlocklistMatchType.EXACT_PHONE,
						toDetailDto(saved, nowPh, nowPh.toLocalDate()),
						entryDto
				);
			}
		}

		// Step 5: Invalid or obviously fake phone (when optional phone is entered) -> SAVE as DENIED
		if (hasPhone && (!validPhMobile || PhoneNormalizer.isObviouslyFake(rawPhone))) {
			String reason = "Phone number is invalid or fake. Entry denied.";
			VisitorLog deniedLog = buildBaseLog(rawName, normName, storedPhone, request, tenant, nowPh, actor);
			deniedLog.setStatus(VisitorEntryStatus.DENIED);
			deniedLog.setMatchType(BlocklistMatchType.INVALID_FAKE_PHONE);
			deniedLog.setDenialReason(reason);
			VisitorLog saved = visitorLogRepository.save(deniedLog);
			return new VisitorCheckInResponse(
					"DENIED",
					reason,
					BlocklistMatchType.INVALID_FAKE_PHONE,
					toDetailDto(saved, nowPh, nowPh.toLocalDate()),
					null
			);
		}

		// Step 6: Exact normalized full-name match on active blocklist (even if phone differs or is omitted) -> SAVE as DENIED
		BlocklistEntry exactNameMatch = activeBlocklist.stream()
				.filter(e -> e.getNormalizedName().equals(normName))
				.findFirst()
				.orElse(null);
		if (exactNameMatch != null) {
			String reason = "This name matches " + exactNameMatch.getFullName() + " on the blocklist. Entry denied.";
			VisitorLog deniedLog = buildBaseLog(rawName, normName, normPhone, request, tenant, nowPh, actor);
			deniedLog.setStatus(VisitorEntryStatus.DENIED);
			deniedLog.setMatchType(BlocklistMatchType.EXACT_NAME);
			deniedLog.setMatchedBlocklistEntry(exactNameMatch);
			deniedLog.setDenialReason(reason);
			VisitorLog saved = visitorLogRepository.save(deniedLog);
			BlocklistEntryDto entryDto = blocklistService.toDto(exactNameMatch);
			return new VisitorCheckInResponse(
					"DENIED",
					reason,
					BlocklistMatchType.EXACT_NAME,
					toDetailDto(saved, nowPh, nowPh.toLocalDate()),
					entryDto
			);
		}

		// Step 7: Open visit duplicate phone (when provided) or normalized name -> 409 CONFLICT, do NOT save
		if (hasPhone && visitorLogRepository.existsByContactNumberAndStatusAndTimeOutIsNull(normPhone, VisitorEntryStatus.ALLOWED)) {
			throw BusinessRuleException.conflict(
					"OPEN_VISIT_EXISTS",
					"This contact number already has an open visit. Record time out first."
			);
		}
		if (visitorLogRepository.existsByNormalizedNameAndStatusAndTimeOutIsNull(normName, VisitorEntryStatus.ALLOWED)) {
			throw BusinessRuleException.conflict(
					"OPEN_VISIT_EXISTS",
					"This visitor already has an open visit. Record time out first."
			);
		}

		// Step 8: Near-match WARNING (similar name OR 1-digit phone diff)
		BlocklistEntry nearMatchEntry = null;
		BlocklistMatchType nearMatchType = null;
		for (BlocklistEntry entry : activeBlocklist) {
			if (NameNormalizer.isSimilar(normName, entry.getNormalizedName())) {
				nearMatchEntry = entry;
				nearMatchType = BlocklistMatchType.SIMILAR_NAME;
				break;
			}
		}
		if (nearMatchEntry == null && hasPhone && normPhone != null) {
			for (BlocklistEntry entry : activeBlocklist) {
				if (entry.getContactNumber() != null && PhoneNormalizer.hammingDistance(normPhone, entry.getContactNumber()) == 1) {
					nearMatchEntry = entry;
					nearMatchType = BlocklistMatchType.SIMILAR_PHONE;
					break;
				}
			}
		}

		if (nearMatchEntry != null) {
			String warningMsg = nearMatchType == BlocklistMatchType.SIMILAR_NAME
					? "Possible match with blocklist entry " + nearMatchEntry.getFullName()
					+ " (similar name). Confirm identity before allowing entry."
					: "Possible match with blocklist entry " + nearMatchEntry.getFullName()
					+ " (phone differs by 1 digit). Confirm identity before allowing entry.";
			BlocklistEntryDto entryDto = blocklistService.toDto(nearMatchEntry);

			if (!Boolean.TRUE.equals(request.proceedDespiteWarning())) {
				return new VisitorCheckInResponse(
						"WARNING",
						warningMsg,
						nearMatchType,
						null,
						entryDto
				);
			}

			VisitorLog allowedWithWarning = buildBaseLog(rawName, normName, normPhone, request, tenant, nowPh, actor);
			allowedWithWarning.setStatus(VisitorEntryStatus.ALLOWED);
			allowedWithWarning.setMatchType(nearMatchType);
			allowedWithWarning.setMatchedBlocklistEntry(nearMatchEntry);
			allowedWithWarning.setWarningAcknowledged(true);
			allowedWithWarning.setWarningDetails(warningMsg);
			VisitorLog saved = visitorLogRepository.save(allowedWithWarning);
			return new VisitorCheckInResponse(
					"ALLOWED",
					"Visitor checked in with acknowledged blocklist warning.",
					nearMatchType,
					toDetailDto(saved, nowPh, nowPh.toLocalDate()),
					entryDto
			);
		}

		// Step 9: Normal ALLOWED check-in
		VisitorLog allowedLog = buildBaseLog(rawName, normName, normPhone, request, tenant, nowPh, actor);
		allowedLog.setStatus(VisitorEntryStatus.ALLOWED);
		allowedLog.setMatchType(BlocklistMatchType.NONE);
		VisitorLog saved = visitorLogRepository.save(allowedLog);

		return new VisitorCheckInResponse(
				"ALLOWED",
				"Visitor checked in successfully.",
				BlocklistMatchType.NONE,
				toDetailDto(saved, nowPh, nowPh.toLocalDate()),
				null
		);
	}

	@Transactional
	public VisitorDetailDto recordTimeOut(Long id, TimeOutRequest request) {
		VisitorLog log = ResourceNotFoundException.requireFound(visitorLogRepository.findById(id), "VisitorLog", id);

		if (log.getStatus() == VisitorEntryStatus.DENIED) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_TIMEOUT_DENIED",
					"Cannot record time out for a denied visitor entry."
			);
		}
		if (log.getTimeOut() != null) {
			throw BusinessRuleException.conflict(
					"ALREADY_TIMED_OUT",
					"This visitor already has a recorded time out."
			);
		}

		LocalDateTime nowPh = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		LocalDateTime effectiveTimeOut = (request != null && request.timeOut() != null)
				? request.timeOut()
				: nowPh;

		validateTimeOut(effectiveTimeOut, log.getTimeIn(), nowPh);

		log.setTimeOut(effectiveTimeOut);
		VisitorLog saved = visitorLogRepository.save(log);
		return toDetailDto(saved, nowPh, nowPh.toLocalDate());
	}

	@Transactional
	public VisitorDetailDto updateVisitor(Long id, UpdateVisitorLogRequest request) {
		VisitorLog log = ResourceNotFoundException.requireFound(visitorLogRepository.findById(id), "VisitorLog", id);

		// Reject any attempt to change status (especially DENIED -> ALLOWED)
		if (request.status() != null && request.status() != log.getStatus()) {
			if (log.getStatus() == VisitorEntryStatus.DENIED && request.status() == VisitorEntryStatus.ALLOWED) {
				throw BusinessRuleException.unprocessable(
						"CANNOT_ALLOW_DENIED_VISITOR",
						"A denied visitor record cannot be changed to allowed."
				);
			}
			throw BusinessRuleException.unprocessable(
					"CANNOT_CHANGE_VISITOR_STATUS",
					"Visitor entry status cannot be modified."
			);
		}

		// Reject any attempt to change timeIn
		if (request.timeIn() != null
				&& !request.timeIn().truncatedTo(ChronoUnit.SECONDS).equals(log.getTimeIn().truncatedTo(ChronoUnit.SECONDS))) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_CHANGE_TIME_IN",
					"Time in cannot be modified."
			);
		}

		// Validate timeOut rules
		if (log.getStatus() == VisitorEntryStatus.DENIED && request.timeOut() != null) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_TIMEOUT_DENIED",
					"Cannot set time out on a denied visitor record."
			);
		}
		LocalDateTime nowPh = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		if (request.timeOut() != null) {
			validateTimeOut(request.timeOut(), log.getTimeIn(), nowPh);
		}

		// Validate target tenant (changing to a MOVED_OUT tenant is DENIED)
		Tenant currentTenant = log.getTenant();
		Tenant targetTenant = ResourceNotFoundException.requireFound(
				tenantRepository.findById(request.tenantId()), "Tenant", request.tenantId()
		);
		boolean tenantChanged = !Objects.equals(currentTenant.getId(), targetTenant.getId());
		if (tenantChanged && targetTenant.getStatus() != TenantStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"TENANT_MOVED_OUT",
					"Cannot reassign a visitor log to a moved-out tenant."
			);
		}

		// Standardize new name, purpose, ID verification & optional phone
		if (log.getStatus() == VisitorEntryStatus.ALLOWED && Boolean.FALSE.equals(request.idVerified())) {
			throw BusinessRuleException.unprocessable(
					"ID_VERIFICATION_REQUIRED",
					"Physical ID verification cannot be unchecked for an allowed visitor."
			);
		}
		boolean effectiveIdVerified = request.idVerified() != null ? request.idVerified() : log.isIdVerified();

		String newVisitorName = validateVisitorName(request.visitorName());
		String newNormName = NameNormalizer.normalize(newVisitorName);
		String validPurpose = validatePurpose(request.purpose());

		String rawNewPhone = request.contactNumber() == null ? "" : request.contactNumber().trim();
		String oldContactNumber = log.getContactNumber();
		String newContactNumber;

		boolean sameRawPhoneOnDenied = log.getStatus() == VisitorEntryStatus.DENIED
				&& !rawNewPhone.isEmpty()
				&& Objects.equals(rawNewPhone, oldContactNumber);

		if (rawNewPhone.isEmpty()) {
			newContactNumber = null;
		} else if (sameRawPhoneOnDenied) {
			newContactNumber = oldContactNumber;
		} else {
			newContactNumber = PhoneNormalizer.normalizeAndValidate(rawNewPhone, "Contact number");
		}

		// Sync active blocklist and check exact phone / exact name match on edit
		List<BlocklistEntry> activeBlocklist = blocklistService.getActiveEntriesSynced();
		boolean checkPhoneBlocklist = newContactNumber != null
				&& (log.getStatus() == VisitorEntryStatus.ALLOWED
						|| !Objects.equals(newContactNumber, oldContactNumber));
		boolean checkNameBlocklist = log.getStatus() == VisitorEntryStatus.ALLOWED
				|| !Objects.equals(newNormName, log.getNormalizedName());

		if (checkPhoneBlocklist && PhoneNormalizer.isValidPhMobile(newContactNumber)) {
			for (BlocklistEntry entry : activeBlocklist) {
				if (entry.getContactNumber() != null && entry.getContactNumber().equals(newContactNumber)) {
					throw BusinessRuleException.unprocessable(
							"BLOCKLIST_PHONE_MATCH",
							"Contact number matches active blocklist entry (" + entry.getFullName() + ")."
					);
				}
			}
		}
		if (checkNameBlocklist) {
			for (BlocklistEntry entry : activeBlocklist) {
				if (entry.getNormalizedName().equals(newNormName)) {
					throw BusinessRuleException.unprocessable(
							"BLOCKLIST_NAME_MATCH",
							"Visitor name matches active blocklist entry (" + entry.getFullName() + ")."
					);
				}
			}
		}

		// Prevent creating duplicate open visit on another active visit when phone/name changes or timeOut cleared
		if (log.getStatus() == VisitorEntryStatus.ALLOWED && request.timeOut() == null) {
			if (newContactNumber != null && visitorLogRepository.existsByContactNumberAndStatusAndTimeOutIsNullAndIdNot(
					newContactNumber, VisitorEntryStatus.ALLOWED, log.getId())) {
				throw BusinessRuleException.conflict(
						"OPEN_VISIT_EXISTS",
						"This contact number already has an open visit. Record time out first."
				);
			}
			if (visitorLogRepository.existsByNormalizedNameAndStatusAndTimeOutIsNullAndIdNot(
					newNormName, VisitorEntryStatus.ALLOWED, log.getId())) {
				throw BusinessRuleException.conflict(
						"OPEN_VISIT_EXISTS",
						"This visitor already has an open visit. Record time out first."
				);
			}
		}

		// Detect auditable changes across all mutable visitor log fields
		boolean nameChanged = !Objects.equals(log.getVisitorName(), newVisitorName);
		boolean phoneChanged = !Objects.equals(oldContactNumber, newContactNumber);
		boolean purposeChanged = !Objects.equals(log.getPurpose(), validPurpose);
		boolean idVerifiedChanged = log.isIdVerified() != effectiveIdVerified;
		boolean hostConfirmedChanged = log.isHostConfirmed() != request.hostConfirmed();
		boolean timeOutChanged = !Objects.equals(log.getTimeOut(), request.timeOut());

		Map<String, Object> oldValues = snapshotForAudit(log);

		log.setVisitorName(newVisitorName);
		log.setNormalizedName(newNormName);
		log.setContactNumber(newContactNumber);
		log.setPurpose(validPurpose);
		log.setIdVerified(effectiveIdVerified);
		log.setHostConfirmed(request.hostConfirmed());
		log.setTimeOut(request.timeOut());
		if (tenantChanged) {
			log.setTenant(targetTenant);
			Room room = targetTenant.getRoom();
			log.setRoomNumberSnapshot(room != null ? room.getRoomNumber() : null);
			log.setRoomStatusSnapshot(room != null ? room.getStatus() : null);
		}

		VisitorLog saved = visitorLogRepository.save(log);

		if (timeOutChanged || tenantChanged || nameChanged || phoneChanged
				|| purposeChanged || idVerifiedChanged || hostConfirmedChanged) {
			Map<String, Object> newValues = snapshotForAudit(saved);
			auditService.record(
					AuditAction.VISITOR_EDIT,
					AuditEntityType.VISITOR,
					saved.getId(),
					"Edited visitor log #" + saved.getId() + " (" + saved.getVisitorName() + ")",
					oldValues,
					newValues
			);
		}

		return toDetailDto(saved, nowPh, nowPh.toLocalDate());
	}

	@Transactional
	public void deleteVisitor(Long id) {
		VisitorLog log = ResourceNotFoundException.requireFound(visitorLogRepository.findById(id), "VisitorLog", id);

		if (log.getStatus() == VisitorEntryStatus.DENIED) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_DELETE_DENIED_VISITOR",
					"Denied visitor records cannot be deleted."
			);
		}

		Map<String, Object> oldValues = snapshotForAudit(log);
		String visitorName = log.getVisitorName();

		visitorLogRepository.delete(log);
		visitorLogRepository.flush();

		auditService.record(
				AuditAction.VISITOR_DELETE,
				AuditEntityType.VISITOR,
				id,
				"Deleted visitor log #" + id + " (" + visitorName + ")",
				oldValues,
				null
		);
	}

	private VisitorLog buildBaseLog(
			String rawName,
			String normName,
			String phone,
			VisitorCheckInRequest request,
			Tenant tenant,
			LocalDateTime timeIn,
			User actor
	) {
		VisitorLog log = new VisitorLog();
		log.setVisitorName(rawName);
		log.setNormalizedName(normName);
		log.setContactNumber(phone);
		log.setPurpose(validatePurpose(request.purpose()));
		log.setTenant(tenant);
		Room room = tenant.getRoom();
		log.setRoomNumberSnapshot(room != null ? room.getRoomNumber() : null);
		log.setRoomStatusSnapshot(room != null ? room.getStatus() : null);
		log.setIdVerified(request.idVerified());
		log.setHostConfirmed(request.hostConfirmed());
		log.setTimeIn(timeIn);
		log.setTimeOut(null);
		log.setRecordedBy(actor);
		return log;
	}

	private String validateVisitorName(String rawName) {
		String trimmed = NameNormalizer.normalizeWhitespace(rawName);
		if (trimmed.length() < 2
				|| !NameNormalizer.hasValidPersonNameCharacters(trimmed)
				|| NameNormalizer.normalize(trimmed).isEmpty()) {
			throw BusinessRuleException.unprocessable(
					"INVALID_VISITOR_NAME",
					"Visitor name must be at least 2 characters and contain valid letters."
			);
		}
		return trimmed;
	}

	private String validatePurpose(String rawPurpose) {
		String trimmed = rawPurpose == null ? "" : rawPurpose.trim();
		if (trimmed.length() < 2 || !NameNormalizer.containsLetter(trimmed)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_PURPOSE",
					"Purpose of visit must contain valid text (at least 2 characters)."
			);
		}
		return trimmed;
	}

	private void validateTimeOut(LocalDateTime timeOut, LocalDateTime timeIn, LocalDateTime nowPh) {
		if (timeOut.isBefore(timeIn)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_TIME_OUT",
					"Time out cannot be earlier than time in."
			);
		}
		if (timeOut.isAfter(nowPh.plusMinutes(FUTURE_TIMEOUT_GRACE_MINUTES))) {
			throw BusinessRuleException.unprocessable(
					"INVALID_TIME_OUT",
					"Time out cannot be in the future."
			);
		}
	}

	private VisitorListDto toListDto(VisitorLog log, LocalDateTime nowPh, LocalDate todayPh) {
		BlocklistEntry matched = log.getMatchedBlocklistEntry();
		Long elapsedMinutes = computeElapsedMinutes(log, nowPh);
		boolean flaggedPreviousDay = isFlaggedPreviousDay(log, todayPh);
		String maskedPhone = (log.getContactNumber() != null && !log.getContactNumber().isBlank())
				? PhoneNormalizer.maskPhone(log.getContactNumber())
				: null;

		return new VisitorListDto(
				log.getId(),
				log.getVisitorName(),
				maskedPhone,
				log.getPurpose(),
				log.getTenant() != null ? log.getTenant().getId() : null,
				log.getTenant() != null ? log.getTenant().getFullName() : null,
				log.getRoomNumberSnapshot(),
				log.getRoomStatusSnapshot(),
				log.isIdVerified(),
				log.isHostConfirmed(),
				log.getTimeIn(),
				log.getTimeOut(),
				log.getRecordedBy() != null ? log.getRecordedBy().getId() : null,
				log.getRecordedBy() != null ? log.getRecordedBy().getFullName() : null,
				log.getStatus(),
				log.getMatchType(),
				matched != null ? matched.getId() : null,
				matched != null ? matched.getFullName() : null,
				matched != null ? matched.getReasonCategory() : null,
				matched != null ? matched.getReason() : null,
				log.getDenialReason(),
				log.isWarningAcknowledged(),
				log.getWarningDetails(),
				elapsedMinutes,
				flaggedPreviousDay,
				log.getCreatedAt(),
				log.getUpdatedAt()
		);
	}

	private VisitorDetailDto toDetailDto(VisitorLog log, LocalDateTime nowPh, LocalDate todayPh) {
		BlocklistEntry matched = log.getMatchedBlocklistEntry();
		Long elapsedMinutes = computeElapsedMinutes(log, nowPh);
		boolean flaggedPreviousDay = isFlaggedPreviousDay(log, todayPh);
		String maskedPhone = (log.getContactNumber() != null && !log.getContactNumber().isBlank())
				? PhoneNormalizer.maskPhone(log.getContactNumber())
				: null;

		return new VisitorDetailDto(
				log.getId(),
				log.getVisitorName(),
				log.getNormalizedName(),
				log.getContactNumber(),
				maskedPhone,
				log.getPurpose(),
				log.getTenant() != null ? log.getTenant().getId() : null,
				log.getTenant() != null ? log.getTenant().getFullName() : null,
				log.getTenant() != null ? log.getTenant().getStatus() : null,
				log.getRoomNumberSnapshot(),
				log.getRoomStatusSnapshot(),
				log.isIdVerified(),
				log.isHostConfirmed(),
				log.getTimeIn(),
				log.getTimeOut(),
				log.getRecordedBy() != null ? log.getRecordedBy().getId() : null,
				log.getRecordedBy() != null ? log.getRecordedBy().getFullName() : null,
				log.getStatus(),
				log.getMatchType(),
				matched != null ? matched.getId() : null,
				matched != null ? matched.getFullName() : null,
				matched != null ? matched.getReasonCategory() : null,
				matched != null ? matched.getReason() : null,
				log.getDenialReason(),
				log.isWarningAcknowledged(),
				log.getWarningDetails(),
				elapsedMinutes,
				flaggedPreviousDay,
				log.getCreatedAt(),
				log.getUpdatedAt()
		);
	}

	private Long computeElapsedMinutes(VisitorLog log, LocalDateTime nowPh) {
		if (log.getStatus() == VisitorEntryStatus.ALLOWED && log.getTimeOut() == null && log.getTimeIn() != null) {
			return Math.max(0L, Duration.between(log.getTimeIn(), nowPh).toMinutes());
		}
		return null;
	}

	private boolean isFlaggedPreviousDay(VisitorLog log, LocalDate todayPh) {
		return log.getStatus() == VisitorEntryStatus.ALLOWED
				&& log.getTimeOut() == null
				&& log.getTimeIn() != null
				&& log.getTimeIn().toLocalDate().isBefore(todayPh);
	}

	private Map<String, Object> snapshotForAudit(VisitorLog log) {
		return AuditMapBuilder.of()
				.put("visitorName", log.getVisitorName())
				.put("contactNumber", log.getContactNumber())
				.put("tenantId", log.getTenant() != null ? log.getTenant().getId() : null)
				.put("tenantName", log.getTenant() != null ? log.getTenant().getFullName() : null)
				.put("purpose", log.getPurpose())
				.put("idVerified", log.isIdVerified())
				.put("hostConfirmed", log.isHostConfirmed())
				.put("timeIn", log.getTimeIn() != null ? log.getTimeIn().toString() : null)
				.put("timeOut", log.getTimeOut() != null ? log.getTimeOut().toString() : null)
				.put("status", log.getStatus() != null ? log.getStatus().name() : null)
				.build();
	}

	private String truncate(String value, int maxLen) {
		if (value == null || value.length() <= maxLen) {
			return value;
		}
		return value.substring(0, maxLen);
	}
}
