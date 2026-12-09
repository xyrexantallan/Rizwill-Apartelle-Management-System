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

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.BlocklistEntryDto;
import com.rizwill.rizwill_apartelle.Dto.TimeOutRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateVisitorLogRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInResponse;
import com.rizwill.rizwill_apartelle.Dto.VisitorDetailDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorListDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSummaryDto;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;
import com.rizwill.rizwill_apartelle.Enum.TenantStatus;
import com.rizwill.rizwill_apartelle.Enum.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VisitorService {

	private static final int MAX_SUGGESTIONS = 10;
	private static final long FUTURE_TIMEOUT_GRACE_MINUTES = 2L;

	private final VisitorLogRepository visitorLogRepository;
	private final BlocklistService blocklistService;
	private final TenantRepository tenantRepository;
	private final Clock clock;

	public VisitorService(
			VisitorLogRepository visitorLogRepository,
			BlocklistService blocklistService,
			TenantRepository tenantRepository,
			Clock clock
	) {
		this.visitorLogRepository = visitorLogRepository;
		this.blocklistService = blocklistService;
		this.tenantRepository = tenantRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<VisitorSuggestionDto> suggestVisitors(String query) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		String trimmed = query.trim();
		String rawPattern = SpecUtils.likePattern(trimmed);
		String phoneQ = PhoneNormalizer.normalize(trimmed);
		String phonePattern = (phoneQ == null || phoneQ.isEmpty()) ? null : "%" + SpecUtils.escapeLike(phoneQ) + "%";

		List<VisitorLog> matches = visitorLogRepository.findMatchingForSuggestions(
				rawPattern, phonePattern, PageRequest.of(0, 50)
		);
		Map<String, VisitorLog> distinct = new LinkedHashMap<>();
		for (VisitorLog log : matches) {
			String normName = NameNormalizer.normalize(log.getVisitorName());
			String key = normName + "|" + (log.getContactNumber() != null ? log.getContactNumber() : "");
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
			long deniedCount = visitorLogRepository.countByStatusAndVisitorNameOrContactNumber(
					VisitorEntryStatus.DENIED,
					latest.getVisitorName(),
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
				String normPhone = PhoneNormalizer.normalize(trimmed);

				List<Predicate> orPredicates = new ArrayList<>();
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("visitorName"), rawPattern));
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("purpose"), rawPattern));
				orPredicates.add(SpecUtils.likePattern(cb, root.get("contactNumber"), rawPattern));
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("tenant").get("fullName"), rawPattern));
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
		Tenant tenant = ResourceNotFoundException.requireFound(
				tenantRepository.findById(request.tenantId()), "Tenant", request.tenantId()
		);
		if (tenant.getStatus() != TenantStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"TENANT_MOVED_OUT",
					"Cannot check in a visitor for a moved-out tenant."
			);
		}

		if (!request.idVerified()) {
			throw BusinessRuleException.unprocessable(
					"ID_VERIFICATION_REQUIRED",
					"Confirm that you visually checked a valid physical ID matching the visitor's name before recording entry."
			);
		}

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

		List<BlocklistEntry> activeBlocklist = blocklistService.getActiveEntriesSynced();

		boolean validPhMobile = hasPhone && PhoneNormalizer.isValidPhMobile(rawPhone);
		if (validPhMobile) {
			BlocklistEntry exactPhoneMatch = activeBlocklist.stream()
					.filter(e -> e.getContactNumber() != null && e.getContactNumber().equals(normPhone))
					.findFirst()
					.orElse(null);
			if (exactPhoneMatch != null) {
				String reason = "This number is on the blocklist as " + exactPhoneMatch.getFullName() + ". Entry denied.";
				VisitorLog deniedLog = buildBaseLog(rawName, normPhone, request, tenant, nowPh, actor);
				deniedLog.setStatus(VisitorEntryStatus.DENIED);
				deniedLog.setMatchedBlocklistEntry(exactPhoneMatch);
				deniedLog.setDenialReason(reason);
				VisitorLog saved = visitorLogRepository.save(deniedLog);
				BlocklistEntryDto entryDto = blocklistService.toDto(exactPhoneMatch);
				return new VisitorCheckInResponse(
						"DENIED",
						reason,
						toDetailDto(saved, nowPh, nowPh.toLocalDate()),
						entryDto
				);
			}
		}

		if (hasPhone && (!validPhMobile || PhoneNormalizer.isObviouslyFake(rawPhone))) {
			String reason = "Phone number is invalid or fake. Entry denied.";
			VisitorLog deniedLog = buildBaseLog(rawName, storedPhone, request, tenant, nowPh, actor);
			deniedLog.setStatus(VisitorEntryStatus.DENIED);
			deniedLog.setDenialReason(reason);
			VisitorLog saved = visitorLogRepository.save(deniedLog);
			return new VisitorCheckInResponse(
					"DENIED",
					reason,
					toDetailDto(saved, nowPh, nowPh.toLocalDate()),
					null
			);
		}

		BlocklistEntry exactNameMatch = activeBlocklist.stream()
				.filter(e -> NameNormalizer.normalize(e.getFullName()).equals(normName))
				.findFirst()
				.orElse(null);
		if (exactNameMatch != null) {
			String reason = "This name matches " + exactNameMatch.getFullName() + " on the blocklist. Entry denied.";
			VisitorLog deniedLog = buildBaseLog(rawName, normPhone, request, tenant, nowPh, actor);
			deniedLog.setStatus(VisitorEntryStatus.DENIED);
			deniedLog.setMatchedBlocklistEntry(exactNameMatch);
			deniedLog.setDenialReason(reason);
			VisitorLog saved = visitorLogRepository.save(deniedLog);
			BlocklistEntryDto entryDto = blocklistService.toDto(exactNameMatch);
			return new VisitorCheckInResponse(
					"DENIED",
					reason,
					toDetailDto(saved, nowPh, nowPh.toLocalDate()),
					entryDto
			);
		}

		if (hasPhone && visitorLogRepository.existsByContactNumberAndStatusAndTimeOutIsNull(normPhone, VisitorEntryStatus.ALLOWED)) {
			throw BusinessRuleException.conflict(
					"OPEN_VISIT_EXISTS",
					"This contact number already has an open visit. Record time out first."
			);
		}
		boolean duplicateOpenName = visitorLogRepository.findByStatusAndTimeOutIsNull(VisitorEntryStatus.ALLOWED)
				.stream()
				.anyMatch(open -> NameNormalizer.normalize(open.getVisitorName()).equals(normName));
		if (duplicateOpenName) {
			throw BusinessRuleException.conflict(
					"OPEN_VISIT_EXISTS",
					"This visitor already has an open visit. Record time out first."
			);
		}

		VisitorLog allowedLog = buildBaseLog(rawName, normPhone, request, tenant, nowPh, actor);
		allowedLog.setStatus(VisitorEntryStatus.ALLOWED);
		VisitorLog saved = visitorLogRepository.save(allowedLog);

		return new VisitorCheckInResponse(
				"ALLOWED",
				"Visitor checked in successfully.",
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

		if (request.timeIn() != null
				&& !request.timeIn().truncatedTo(ChronoUnit.SECONDS).equals(log.getTimeIn().truncatedTo(ChronoUnit.SECONDS))) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_CHANGE_TIME_IN",
					"Time in cannot be modified."
			);
		}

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

		if (log.getStatus() == VisitorEntryStatus.ALLOWED && Boolean.FALSE.equals(request.idVerified())) {
			throw BusinessRuleException.unprocessable(
					"ID_VERIFICATION_REQUIRED",
					"Physical ID verification cannot be unchecked for an allowed visitor."
			);
		}
		boolean effectiveIdVerified = request.idVerified() != null ? request.idVerified() : log.isIdVerified();

		String newVisitorName = validateVisitorName(request.visitorName());
		String newNormName = NameNormalizer.normalize(newVisitorName);
		String oldNormName = NameNormalizer.normalize(log.getVisitorName());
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

		List<BlocklistEntry> activeBlocklist = blocklistService.getActiveEntriesSynced();
		boolean checkPhoneBlocklist = newContactNumber != null
				&& (log.getStatus() == VisitorEntryStatus.ALLOWED
						|| !Objects.equals(newContactNumber, oldContactNumber));
		boolean checkNameBlocklist = log.getStatus() == VisitorEntryStatus.ALLOWED
				|| !Objects.equals(newNormName, oldNormName);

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
				if (NameNormalizer.normalize(entry.getFullName()).equals(newNormName)) {
					throw BusinessRuleException.unprocessable(
							"BLOCKLIST_NAME_MATCH",
							"Visitor name matches active blocklist entry (" + entry.getFullName() + ")."
					);
				}
			}
		}

		if (log.getStatus() == VisitorEntryStatus.ALLOWED && request.timeOut() == null) {
			if (newContactNumber != null && visitorLogRepository.existsByContactNumberAndStatusAndTimeOutIsNullAndIdNot(
					newContactNumber, VisitorEntryStatus.ALLOWED, log.getId())) {
				throw BusinessRuleException.conflict(
						"OPEN_VISIT_EXISTS",
						"This contact number already has an open visit. Record time out first."
				);
			}
			boolean duplicateOpenName = visitorLogRepository.findByStatusAndTimeOutIsNull(VisitorEntryStatus.ALLOWED)
					.stream()
					.anyMatch(open -> !open.getId().equals(log.getId())
							&& NameNormalizer.normalize(open.getVisitorName()).equals(newNormName));
			if (duplicateOpenName) {
				throw BusinessRuleException.conflict(
						"OPEN_VISIT_EXISTS",
						"This visitor already has an open visit. Record time out first."
				);
			}
		}

		log.setVisitorName(newVisitorName);
		log.setContactNumber(newContactNumber);
		log.setPurpose(validPurpose);
		log.setIdVerified(effectiveIdVerified);
		log.setTimeOut(request.timeOut());
		if (tenantChanged) {
			log.setTenant(targetTenant);
		}

		VisitorLog saved = visitorLogRepository.save(log);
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

		visitorLogRepository.delete(log);
		visitorLogRepository.flush();
	}

	private VisitorLog buildBaseLog(
			String rawName,
			String phone,
			VisitorCheckInRequest request,
			Tenant tenant,
			LocalDateTime timeIn,
			User actor
	) {
		VisitorLog log = new VisitorLog();
		log.setVisitorName(rawName);
		log.setContactNumber(phone);
		log.setPurpose(validatePurpose(request.purpose()));
		log.setTenant(tenant);
		log.setIdVerified(request.idVerified());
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
		Room room = log.getTenant() != null ? log.getTenant().getRoom() : null;

		return new VisitorListDto(
				log.getId(),
				log.getVisitorName(),
				maskedPhone,
				log.getPurpose(),
				log.getTenant() != null ? log.getTenant().getId() : null,
				log.getTenant() != null ? log.getTenant().getFullName() : null,
				room != null ? room.getRoomNumber() : null,
				log.isIdVerified(),
				log.getTimeIn(),
				log.getTimeOut(),
				log.getRecordedBy() != null ? log.getRecordedBy().getId() : null,
				log.getRecordedBy() != null ? log.getRecordedBy().getFullName() : null,
				log.getStatus(),
				matched != null ? matched.getId() : null,
				matched != null ? matched.getFullName() : null,
				matched != null ? matched.getReasonCategory() : null,
				matched != null ? matched.getReason() : null,
				log.getDenialReason(),
				elapsedMinutes,
				flaggedPreviousDay
		);
	}

	private VisitorDetailDto toDetailDto(VisitorLog log, LocalDateTime nowPh, LocalDate todayPh) {
		BlocklistEntry matched = log.getMatchedBlocklistEntry();
		Long elapsedMinutes = computeElapsedMinutes(log, nowPh);
		boolean flaggedPreviousDay = isFlaggedPreviousDay(log, todayPh);
		String maskedPhone = (log.getContactNumber() != null && !log.getContactNumber().isBlank())
				? PhoneNormalizer.maskPhone(log.getContactNumber())
				: null;
		Room room = log.getTenant() != null ? log.getTenant().getRoom() : null;

		return new VisitorDetailDto(
				log.getId(),
				log.getVisitorName(),
				log.getContactNumber(),
				maskedPhone,
				log.getPurpose(),
				log.getTenant() != null ? log.getTenant().getId() : null,
				log.getTenant() != null ? log.getTenant().getFullName() : null,
				log.getTenant() != null ? log.getTenant().getStatus() : null,
				room != null ? room.getRoomNumber() : null,
				log.isIdVerified(),
				log.getTimeIn(),
				log.getTimeOut(),
				log.getRecordedBy() != null ? log.getRecordedBy().getId() : null,
				log.getRecordedBy() != null ? log.getRecordedBy().getFullName() : null,
				log.getStatus(),
				matched != null ? matched.getId() : null,
				matched != null ? matched.getFullName() : null,
				matched != null ? matched.getReasonCategory() : null,
				matched != null ? matched.getReason() : null,
				log.getDenialReason(),
				elapsedMinutes,
				flaggedPreviousDay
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

	private static String truncate(String value, int maxLength) {
		if (value == null || value.length() <= maxLength) {
			return value;
		}
		return value.substring(0, maxLength);
	}
}
