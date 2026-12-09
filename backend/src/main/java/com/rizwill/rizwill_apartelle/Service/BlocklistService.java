package com.rizwill.rizwill_apartelle.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.BlocklistEntryDto;
import com.rizwill.rizwill_apartelle.Dto.CreateBlocklistRequest;
import com.rizwill.rizwill_apartelle.Dto.LiftBlocklistRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateBlocklistRequest;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Enum.BlocklistStatus;
import com.rizwill.rizwill_apartelle.Enum.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Repository.BlocklistEntryRepository;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BlocklistService {

	private static final int MIN_REASON_LENGTH = 5;

	private final BlocklistEntryRepository blocklistEntryRepository;
	private final VisitorLogRepository visitorLogRepository;
	private final Clock clock;

	public BlocklistService(
			BlocklistEntryRepository blocklistEntryRepository,
			VisitorLogRepository visitorLogRepository,
			Clock clock
	) {
		this.blocklistEntryRepository = blocklistEntryRepository;
		this.visitorLogRepository = visitorLogRepository;
		this.clock = clock;
	}

	@Transactional
	public int syncExpiredEntries() {
		return blocklistEntryRepository.markExpiredEntries(
				BlocklistStatus.ACTIVE,
				BlocklistStatus.EXPIRED,
				LocalDate.now(clock)
		);
	}

	@Transactional
	public List<BlocklistEntry> getActiveEntriesSynced() {
		syncExpiredEntries();
		return blocklistEntryRepository.findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus.ACTIVE);
	}

	@Transactional(readOnly = true)
	public PageResponse<BlocklistEntryDto> listEntries(
			String nameOrSearch,
			BlocklistStatus status,
			BlocklistReasonCategory category,
			Pageable pageable
	) {
		LocalDate todayPh = LocalDate.now(clock);

		Specification<BlocklistEntry> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (nameOrSearch != null && !nameOrSearch.isBlank()) {
				String trimmed = nameOrSearch.trim();
				String rawPattern = SpecUtils.likePattern(trimmed);
				String normPhone = PhoneNormalizer.normalize(trimmed);

				List<Predicate> orPredicates = new ArrayList<>();
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("fullName"), rawPattern));
				orPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("reason"), rawPattern));
				orPredicates.add(SpecUtils.likePattern(cb, root.get("contactNumber"), rawPattern));
				if (normPhone != null && !normPhone.isEmpty()) {
					orPredicates.add(SpecUtils.likePattern(cb, root.get("contactNumber"), "%" + SpecUtils.escapeLike(normPhone) + "%"));
				}
				predicates.add(cb.or(orPredicates.toArray(new Predicate[0])));
			}
			if (status == BlocklistStatus.ACTIVE) {
				predicates.add(cb.equal(root.get("status"), BlocklistStatus.ACTIVE));
				predicates.add(cb.or(
						cb.isNull(root.get("expiresAt")),
						cb.greaterThanOrEqualTo(root.get("expiresAt"), todayPh)
				));
			} else if (status == BlocklistStatus.EXPIRED) {
				Predicate storedExpired = cb.equal(root.get("status"), BlocklistStatus.EXPIRED);
				Predicate overdueActive = cb.and(
						cb.equal(root.get("status"), BlocklistStatus.ACTIVE),
						cb.isNotNull(root.get("expiresAt")),
						cb.lessThan(root.get("expiresAt"), todayPh)
				);
				predicates.add(cb.or(storedExpired, overdueActive));
			} else {
				SpecUtils.addEqualIfPresent(predicates, cb, root.get("status"), status);
			}
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("reasonCategory"), category);
			return SpecUtils.toPredicate(cb, predicates);
		};

		Page<BlocklistEntry> page = blocklistEntryRepository.findAll(spec, pageable);
		List<Long> ids = page.getContent().stream().map(BlocklistEntry::getId).toList();
		Map<Long, Long> deniedCounts = loadDeniedCounts(ids);
		return PageResponse.from(
				page,
				entry -> toDtoWithEffectiveStatus(entry, deniedCounts.getOrDefault(entry.getId(), 0L), todayPh)
		);
	}

	@Transactional(readOnly = true)
	public BlocklistEntryDto getEntry(Long id) {
		BlocklistEntry entry = ResourceNotFoundException.requireFound(
				blocklistEntryRepository.findById(id), "BlocklistEntry", id
		);
		return toDto(entry);
	}

	@Transactional
	public BlocklistEntryDto createEntry(CreateBlocklistRequest request) {
		syncExpiredEntries();

		String trimmedName = requireValidFullName(request.fullName());
		String normalizedName = NameNormalizer.normalize(trimmedName);
		String normalizedPhone = normalizeOptionalPhone(request.contactNumber());
		String trimmedReason = requireValidReason(request.reason());
		LocalDate effectiveExpiresAt = validateExpiry(request.permanent(), request.expiresAt());

		if (normalizedPhone != null
				&& blocklistEntryRepository.existsByStatusAndContactNumber(BlocklistStatus.ACTIVE, normalizedPhone)) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_BLOCKLIST_PHONE",
					"An active blocklist entry with this contact number already exists."
			);
		}
		boolean duplicateName = blocklistEntryRepository.findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus.ACTIVE)
				.stream()
				.anyMatch(e -> NameNormalizer.normalize(e.getFullName()).equals(normalizedName));
		if (duplicateName) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_BLOCKLIST_NAME",
					"An active blocklist entry with this name already exists."
			);
		}

		User actor = SecurityUtils.currentUser();
		BlocklistEntry entry = new BlocklistEntry();
		entry.setFullName(trimmedName);
		entry.setContactNumber(normalizedPhone);
		entry.setReasonCategory(request.reasonCategory());
		entry.setReason(trimmedReason);
		entry.setExpiresAt(effectiveExpiresAt);
		entry.setStatus(BlocklistStatus.ACTIVE);
		entry.setCreatedBy(actor);

		BlocklistEntry saved = blocklistEntryRepository.save(entry);
		return BlocklistEntryDto.from(saved, 0L);
	}

	@Transactional
	public BlocklistEntryDto updateEntry(Long id, UpdateBlocklistRequest request) {
		syncExpiredEntries();

		BlocklistEntry entry = ResourceNotFoundException.requireFound(
				blocklistEntryRepository.findById(id), "BlocklistEntry", id
		);

		if (entry.getStatus() != BlocklistStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"BLOCKLIST_NOT_ACTIVE",
					"Only active blocklist entries can be edited."
			);
		}

		String trimmedName = requireValidFullName(request.fullName());
		String normalizedName = NameNormalizer.normalize(trimmedName);
		String normalizedPhone = normalizeOptionalPhone(request.contactNumber());
		String trimmedReason = requireValidReason(request.reason());
		LocalDate effectiveExpiresAt = validateExpiry(request.permanent(), request.expiresAt());

		if (normalizedPhone != null
				&& blocklistEntryRepository.existsByStatusAndContactNumberAndIdNot(BlocklistStatus.ACTIVE, normalizedPhone, id)) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_BLOCKLIST_PHONE",
					"Another active blocklist entry with this contact number already exists."
			);
		}
		boolean duplicateName = blocklistEntryRepository.findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus.ACTIVE)
				.stream()
				.anyMatch(e -> !e.getId().equals(id)
						&& NameNormalizer.normalize(e.getFullName()).equals(normalizedName));
		if (duplicateName) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_BLOCKLIST_NAME",
					"Another active blocklist entry with this name already exists."
			);
		}

		entry.setFullName(trimmedName);
		entry.setContactNumber(normalizedPhone);
		entry.setReasonCategory(request.reasonCategory());
		entry.setReason(trimmedReason);
		entry.setExpiresAt(effectiveExpiresAt);

		BlocklistEntry saved = blocklistEntryRepository.save(entry);
		return toDto(saved);
	}

	@Transactional
	public BlocklistEntryDto liftEntry(Long id, LiftBlocklistRequest request) {
		syncExpiredEntries();

		BlocklistEntry entry = ResourceNotFoundException.requireFound(
				blocklistEntryRepository.findById(id), "BlocklistEntry", id
		);

		if (entry.getStatus() != BlocklistStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"BLOCKLIST_NOT_ACTIVE",
					"Only active blocklist entries can be lifted."
			);
		}

		if (request == null || request.reason() == null || request.reason().isBlank()) {
			throw BusinessRuleException.unprocessable(
					"LIFT_REASON_REQUIRED",
					"A reason is required to lift a blocklist entry."
			);
		}

		String liftReason = request.reason().trim();
		if (liftReason.length() < MIN_REASON_LENGTH || !NameNormalizer.containsLetter(liftReason)) {
			throw BusinessRuleException.unprocessable(
					"LIFT_REASON_TOO_SHORT",
					"Please enter a clear reason for lifting the ban (at least " + MIN_REASON_LENGTH + " characters)."
			);
		}

		entry.setStatus(BlocklistStatus.LIFTED);
		entry.setLiftReason(liftReason);

		BlocklistEntry saved = blocklistEntryRepository.save(entry);
		return toDto(saved);
	}

	@Transactional(readOnly = true)
	public BlocklistEntryDto toDto(BlocklistEntry entry) {
		long deniedCount = visitorLogRepository.countByMatchedBlocklistEntryIdAndStatus(
				entry.getId(),
				VisitorEntryStatus.DENIED
		);
		return toDtoWithEffectiveStatus(entry, deniedCount, LocalDate.now(clock));
	}

	private BlocklistEntryDto toDtoWithEffectiveStatus(BlocklistEntry entry, long deniedCount, LocalDate todayPh) {
		BlocklistEntryDto dto = BlocklistEntryDto.from(entry, deniedCount);
		if (isEffectivelyExpired(entry, todayPh)) {
			return new BlocklistEntryDto(
					dto.id(),
					dto.fullName(),
					dto.contactNumber(),
					dto.reasonCategory(),
					dto.reason(),
					dto.permanent(),
					dto.expiresAt(),
					BlocklistStatus.EXPIRED,
					dto.createdById(),
					dto.createdByName(),
					dto.liftReason(),
					dto.deniedAttemptsCount(),
					dto.createdAt()
			);
		}
		return dto;
	}

	private static boolean isEffectivelyExpired(BlocklistEntry entry, LocalDate todayPh) {
		return entry.getStatus() == BlocklistStatus.ACTIVE
				&& entry.getExpiresAt() != null
				&& entry.getExpiresAt().isBefore(todayPh);
	}

	private Map<Long, Long> loadDeniedCounts(Collection<Long> entryIds) {
		if (entryIds == null || entryIds.isEmpty()) {
			return Map.of();
		}
		List<Object[]> rows = visitorLogRepository.countByMatchedBlocklistEntryIdsAndStatus(
				entryIds,
				VisitorEntryStatus.DENIED
		);
		Map<Long, Long> map = new HashMap<>();
		for (Object[] row : rows) {
			Long entryId = ((Number) row[0]).longValue();
			Long count = ((Number) row[1]).longValue();
			map.put(entryId, count);
		}
		return map;
	}

	private String requireValidFullName(String rawName) {
		if (rawName == null || rawName.isBlank()) {
			throw BusinessRuleException.unprocessable("INVALID_BLOCKLIST_NAME", "Full name is required.");
		}
		String trimmed = NameNormalizer.normalizeWhitespace(rawName);
		if (!NameNormalizer.hasValidPersonNameCharacters(trimmed)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_BLOCKLIST_NAME",
					"Full name may only contain letters, spaces, hyphens, apostrophes, periods, and commas."
			);
		}
		if (NameNormalizer.countParts(trimmed) < 2) {
			throw BusinessRuleException.unprocessable(
					"INVALID_BLOCKLIST_NAME",
					"Full name must contain at least 2 parts (first and last name)."
			);
		}
		return trimmed;
	}

	private String normalizeOptionalPhone(String rawPhone) {
		if (rawPhone == null || rawPhone.isBlank()) {
			return null;
		}
		return PhoneNormalizer.normalizeAndValidate(rawPhone, "Contact number");
	}

	private String requireValidReason(String rawReason) {
		if (rawReason == null || rawReason.isBlank()) {
			throw BusinessRuleException.unprocessable("REASON_REQUIRED", "Reason is required.");
		}
		String trimmed = rawReason.trim();
		if (trimmed.length() < MIN_REASON_LENGTH || !NameNormalizer.containsLetter(trimmed)) {
			throw BusinessRuleException.unprocessable(
					"REASON_TOO_SHORT",
					"Please enter a clear reason (at least " + MIN_REASON_LENGTH + " characters)."
			);
		}
		return trimmed;
	}

	private LocalDate validateExpiry(boolean permanent, LocalDate expiresAt) {
		if (permanent) {
			return null;
		}
		if (expiresAt == null) {
			throw BusinessRuleException.unprocessable(
					"EXPIRY_REQUIRED",
					"Expiry date is required for non-permanent blocklist entries."
			);
		}
		LocalDate todayPh = LocalDate.now(clock);
		if (expiresAt.isBefore(todayPh)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_EXPIRY_DATE",
					"Expiry date must be today or a future date."
			);
		}
		return expiresAt;
	}
}
