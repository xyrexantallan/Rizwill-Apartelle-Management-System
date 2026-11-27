package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Service.TenantUnpaidBalanceLookup.UnpaidBalanceSummary;
import com.rizwill.rizwill_apartelle.Dto.AssignRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateTenantRequest;
import com.rizwill.rizwill_apartelle.Dto.MoveOutPreviewResponse;
import com.rizwill.rizwill_apartelle.Dto.MoveOutRequest;
import com.rizwill.rizwill_apartelle.Dto.MoveOutResponse;
import com.rizwill.rizwill_apartelle.Dto.TenantDto;
import com.rizwill.rizwill_apartelle.Dto.TenantOptionDto;
import com.rizwill.rizwill_apartelle.Dto.TransferRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateTenantRequest;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

@Service
public class TenantService {

	private static final LocalDate MIN_MOVE_IN_DATE = LocalDate.of(2015, 1, 1);

	private final TenantRepository tenantRepository;
	private final RoomRepository roomRepository;
	private final ObjectProvider<TenantUnpaidBalanceLookup> unpaidBalanceLookupProvider;
	private final Clock clock;

	public TenantService(
			TenantRepository tenantRepository,
			RoomRepository roomRepository,
			ObjectProvider<TenantUnpaidBalanceLookup> unpaidBalanceLookupProvider,
			Clock clock
	) {
		this.tenantRepository = tenantRepository;
		this.roomRepository = roomRepository;
		this.unpaidBalanceLookupProvider = unpaidBalanceLookupProvider;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<TenantDto> listTenants(
			TenantStatus status,
			Long roomId,
			String search,
			Pageable pageable
	) {
		Specification<Tenant> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			Join<Tenant, Room> roomJoin = root.join("room", JoinType.LEFT);

			if (status != null) {
				predicates.add(cb.equal(root.get("status"), status));
			}
			if (roomId != null) {
				predicates.add(cb.equal(roomJoin.get("id"), roomId));
			}
			if (search != null && !search.isBlank()) {
				String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(
						cb.like(cb.lower(root.get("fullName")), pattern),
						cb.like(cb.lower(root.get("normalizedName")), pattern),
						cb.like(cb.lower(root.get("contactNumber")), pattern),
						cb.like(cb.lower(roomJoin.get("roomNumber")), pattern)
				));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};

		Page<Tenant> page = tenantRepository.findAll(spec, pageable);
		return PageResponse.from(page, TenantDto::from);
	}

	@Transactional(readOnly = true)
	public List<TenantDto> listActiveTenants() {
		return tenantRepository.findByStatusOrderByFullNameAsc(TenantStatus.ACTIVE)
				.stream()
				.map(TenantDto::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public List<TenantOptionDto> listTenantOptions(TenantStatus status) {
		return tenantRepository.findAllForOptions(status)
				.stream()
				.map(TenantOptionDto::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public TenantDto getTenant(Long id) {
		Tenant tenant = requireTenant(id);
		UnpaidBalanceSummary summary = lookupUnpaidSummary(tenant.getId());
		return TenantDto.from(tenant, summary);
	}

	@Transactional
	public TenantDto createTenant(CreateTenantRequest request) {
		String fullName = validateTenantFullName(request.fullName());
		String normalizedName = NameNormalizer.normalize(fullName);

		String normalizedContact = PhoneNormalizer.normalizeAndValidate(request.contactNumber(), "Contact number");
		EmergencyContact emergency = validateEmergencyContact(
				request.emergencyContactName(),
				request.emergencyContactNumber(),
				normalizedContact
		);
		validateMoveInDate(request.moveInDate());

		if (tenantRepository.existsByNormalizedNameAndContactNumberAndStatus(
				normalizedName, normalizedContact, TenantStatus.ACTIVE)) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_ACTIVE_TENANT",
					"An active tenant with this name and contact number already exists."
			);
		}

		Tenant tenant = new Tenant();
		tenant.setFullName(fullName);
		tenant.setNormalizedName(normalizedName);
		tenant.setContactNumber(normalizedContact);
		tenant.setEmergencyContactName(emergency.name());
		tenant.setEmergencyContactNumber(emergency.phone());
		tenant.setMoveInDate(request.moveInDate());
		tenant.setStatus(TenantStatus.ACTIVE);

		Room assignedRoom = null;
		if (request.roomId() != null) {
			assignedRoom = roomRepository.findByIdForUpdate(request.roomId())
					.orElseThrow(() -> new ResourceNotFoundException("Room", request.roomId()));
			validateRoomCanAcceptTenant(assignedRoom);
			tenant.setRoom(assignedRoom);
		}

		Tenant saved = tenantRepository.saveAndFlush(tenant);
		if (assignedRoom != null) {
			long activeCount = tenantRepository.countByRoomIdAndStatus(assignedRoom.getId(), TenantStatus.ACTIVE);
			RoomService.recalculateOccupancyStatus(assignedRoom, activeCount);
			roomRepository.save(assignedRoom);
		}

		return TenantDto.from(saved, UnpaidBalanceSummary.ZERO);
	}

	@Transactional
	public TenantDto updateTenant(Long id, UpdateTenantRequest request) {
		Tenant tenant = requireTenant(id);

		String fullName = validateTenantFullName(request.fullName());
		String normalizedName = NameNormalizer.normalize(fullName);

		String normalizedContact = PhoneNormalizer.normalizeAndValidate(request.contactNumber(), "Contact number");
		EmergencyContact emergency = validateEmergencyContact(
				request.emergencyContactName(),
				request.emergencyContactNumber(),
				normalizedContact
		);
		validateMoveInDate(request.moveInDate());

		if (tenant.getStatus() == TenantStatus.ACTIVE
				&& tenantRepository.existsByNormalizedNameAndContactNumberAndStatusAndIdNot(
						normalizedName, normalizedContact, TenantStatus.ACTIVE, tenant.getId())) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_ACTIVE_TENANT",
					"Another active tenant already has this name and contact number."
			);
		}

		if (tenant.getMoveOutDate() != null && request.moveInDate().isAfter(tenant.getMoveOutDate())) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MOVE_IN_DATE",
					"Move-in date cannot be later than the move-out date."
			);
		}

		tenant.setFullName(fullName);
		tenant.setNormalizedName(normalizedName);
		tenant.setContactNumber(normalizedContact);
		tenant.setEmergencyContactName(emergency.name());
		tenant.setEmergencyContactNumber(emergency.phone());
		tenant.setMoveInDate(request.moveInDate());

		Tenant saved = tenantRepository.save(tenant);
		return TenantDto.from(saved, lookupUnpaidSummary(saved.getId()));
	}

	@Transactional
	public TenantDto assignRoom(Long tenantId, AssignRoomRequest request) {
		Tenant tenant = requireTenant(tenantId);
		if (tenant.getStatus() != TenantStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"TENANT_MOVED_OUT",
					"Cannot assign a room to a moved-out tenant."
			);
		}
		if (tenant.getRoom() != null) {
			throw BusinessRuleException.conflict(
					"TENANT_ALREADY_ASSIGNED",
					"Tenant is already assigned to room " + tenant.getRoom().getRoomNumber() + ". Transfer rooms instead."
			);
		}

		Room room = roomRepository.findByIdForUpdate(request.roomId())
				.orElseThrow(() -> new ResourceNotFoundException("Room", request.roomId()));
		validateRoomCanAcceptTenant(room);

		tenant.setRoom(room);
		Tenant saved = tenantRepository.saveAndFlush(tenant);

		long activeCount = tenantRepository.countByRoomIdAndStatus(room.getId(), TenantStatus.ACTIVE);
		RoomService.recalculateOccupancyStatus(room, activeCount);
		roomRepository.save(room);

		return TenantDto.from(saved, lookupUnpaidSummary(saved.getId()));
	}

	@Transactional
	public TenantDto transferRoom(Long tenantId, TransferRoomRequest request) {
		Tenant tenant = requireTenant(tenantId);
		if (tenant.getStatus() != TenantStatus.ACTIVE) {
			throw BusinessRuleException.unprocessable(
					"TENANT_MOVED_OUT",
					"Cannot transfer a moved-out tenant."
			);
		}
		if (tenant.getRoom() == null) {
			throw BusinessRuleException.unprocessable(
					"TENANT_NO_ROOM",
					"Tenant is not currently assigned to a room. Assign a room first."
			);
		}

		Long oldRoomId = tenant.getRoom().getId();
		Long targetRoomId = request.targetRoomId();
		if (oldRoomId.equals(targetRoomId)) {
			throw BusinessRuleException.unprocessable(
					"SAME_ROOM_TRANSFER",
					"Tenant is already assigned to this room. Choose a different destination room."
			);
		}

		// Lock both rooms in deterministic ID order to prevent deadlocks
		Long firstLockId = Math.min(oldRoomId, targetRoomId);
		Long secondLockId = Math.max(oldRoomId, targetRoomId);
		Room firstLocked = roomRepository.findByIdForUpdate(firstLockId)
				.orElseThrow(() -> new ResourceNotFoundException("Room", firstLockId));
		Room secondLocked = roomRepository.findByIdForUpdate(secondLockId)
				.orElseThrow(() -> new ResourceNotFoundException("Room", secondLockId));

		Room oldRoom = oldRoomId.equals(firstLockId) ? firstLocked : secondLocked;
		Room targetRoom = targetRoomId.equals(firstLockId) ? firstLocked : secondLocked;

		validateRoomCanAcceptTenant(targetRoom);

		tenant.setRoom(targetRoom);
		Tenant saved = tenantRepository.saveAndFlush(tenant);

		long oldActiveCount = tenantRepository.countByRoomIdAndStatus(oldRoom.getId(), TenantStatus.ACTIVE);
		RoomService.recalculateOccupancyStatus(oldRoom, oldActiveCount);
		roomRepository.save(oldRoom);

		long targetActiveCount = tenantRepository.countByRoomIdAndStatus(targetRoom.getId(), TenantStatus.ACTIVE);
		RoomService.recalculateOccupancyStatus(targetRoom, targetActiveCount);
		roomRepository.save(targetRoom);

		return TenantDto.from(saved, lookupUnpaidSummary(saved.getId()));
	}

	@Transactional(readOnly = true)
	public MoveOutPreviewResponse getMoveOutPreview(Long tenantId) {
		Tenant tenant = requireTenant(tenantId);
		if (tenant.getStatus() == TenantStatus.MOVED_OUT) {
			throw BusinessRuleException.conflict(
					"ALREADY_MOVED_OUT",
					"This tenant has already moved out."
			);
		}
		UnpaidBalanceSummary summary = lookupUnpaidSummary(tenant.getId());
		return new MoveOutPreviewResponse(
				summary.unpaidBillCount(),
				summary.unpaidBalance(),
				buildUnpaidWarning(summary)
		);
	}

	@Transactional
	public MoveOutResponse moveOut(Long tenantId, MoveOutRequest request) {
		Tenant tenant = requireTenant(tenantId);
		if (tenant.getStatus() == TenantStatus.MOVED_OUT) {
			throw BusinessRuleException.conflict(
					"ALREADY_MOVED_OUT",
					"This tenant has already moved out."
			);
		}

		LocalDate todayPh = LocalDate.now(clock);
		LocalDate moveOutDate = (request != null && request.moveOutDate() != null)
				? request.moveOutDate()
				: todayPh;
		if (moveOutDate.isBefore(tenant.getMoveInDate())) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MOVE_OUT_DATE",
					"Move-out date cannot be earlier than the move-in date (" + tenant.getMoveInDate() + ")."
			);
		}
		if (moveOutDate.isAfter(todayPh)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MOVE_OUT_DATE",
					"Move-out date cannot be in the future."
			);
		}

		Room historicalRoom = tenant.getRoom();
		tenant.setStatus(TenantStatus.MOVED_OUT);
		tenant.setMoveOutDate(moveOutDate);
		// Keep tenant.room intact as the historical room while freeing occupancy
		Tenant saved = tenantRepository.saveAndFlush(tenant);

		if (historicalRoom != null) {
			Room lockedRoom = roomRepository.findByIdForUpdate(historicalRoom.getId())
					.orElseThrow(() -> new ResourceNotFoundException("Room", historicalRoom.getId()));
			long remainingActive = tenantRepository.countByRoomIdAndStatus(lockedRoom.getId(), TenantStatus.ACTIVE);
			RoomService.recalculateOccupancyStatus(lockedRoom, remainingActive);
			roomRepository.save(lockedRoom);
		}

		// Move-out is NEVER blocked for unpaid bills; surface a clear warning instead
		UnpaidBalanceSummary summary = lookupUnpaidSummary(saved.getId());
		String warning = buildUnpaidWarning(summary);

		return new MoveOutResponse(
				TenantDto.from(saved, summary),
				summary.unpaidBillCount(),
				summary.unpaidBalance(),
				warning
		);
	}

	private void validateRoomCanAcceptTenant(Room room) {
		if (room.getStatus() == RoomStatus.UNAVAILABLE) {
			throw BusinessRuleException.unprocessable(
					"ROOM_UNAVAILABLE",
					"Room " + room.getRoomNumber() + " is currently marked unavailable."
			);
		}
		long activeCount = tenantRepository.countByRoomIdAndStatus(room.getId(), TenantStatus.ACTIVE);
		if (activeCount >= room.getCapacity() || room.getStatus() == RoomStatus.OCCUPIED) {
			throw BusinessRuleException.conflict(
					"ROOM_FULL",
					"Room " + room.getRoomNumber() + " is already at full capacity ("
							+ activeCount + "/" + room.getCapacity() + ").",
					Map.of("roomId", room.getId(), "activeTenantCount", activeCount, "capacity", room.getCapacity())
			);
		}
	}

	private UnpaidBalanceSummary lookupUnpaidSummary(Long tenantId) {
		TenantUnpaidBalanceLookup lookup = unpaidBalanceLookupProvider.getIfAvailable();
		if (lookup == null) {
			return UnpaidBalanceSummary.ZERO;
		}
		UnpaidBalanceSummary raw = lookup.getUnpaidSummary(tenantId);
		if (raw == null) {
			return UnpaidBalanceSummary.ZERO;
		}
		return new UnpaidBalanceSummary(
				Math.max(0L, raw.unpaidBillCount()),
				MoneyUtils.scale(raw.unpaidBalance())
		);
	}

	private static String buildUnpaidWarning(UnpaidBalanceSummary summary) {
		if (summary.unpaidBillCount() > 0 || summary.unpaidBalance().compareTo(BigDecimal.ZERO) > 0) {
			return "This tenant still has " + summary.unpaidBillCount()
					+ " unpaid bill(s) totaling " + MoneyUtils.formatPeso(summary.unpaidBalance())
					+ ". Move-out is allowed and unpaid bills remain tracked in Overdue Bills.";
		}
		return null;
	}

	private String validateTenantFullName(String rawName) {
		String cleaned = collapseSpaces(rawName);
		if (cleaned == null || !NameNormalizer.hasValidPersonNameCharacters(cleaned)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_TENANT_NAME",
					"Tenant full name may only contain letters, spaces, hyphens, apostrophes, periods, and commas."
			);
		}
		if (NameNormalizer.countParts(cleaned) < 2) {
			throw BusinessRuleException.unprocessable(
					"INVALID_TENANT_NAME",
					"Tenant full name must include both first and last name."
			);
		}
		return cleaned;
	}

	private EmergencyContact validateEmergencyContact(
			String rawName,
			String rawPhone,
			String normalizedTenantPhone
	) {
		String emName = collapseSpaces(rawName);
		String emPhoneRaw = trimToNull(rawPhone);
		if ((emName != null) != (emPhoneRaw != null)) {
			throw BusinessRuleException.unprocessable(
					"INCOMPLETE_EMERGENCY_CONTACT",
					"Provide both emergency contact name and mobile number, or leave both blank."
			);
		}
		if (emName == null) {
			return new EmergencyContact(null, null);
		}
		if (!NameNormalizer.hasValidPersonNameCharacters(emName) || emName.length() < 2) {
			throw BusinessRuleException.unprocessable(
					"INVALID_EMERGENCY_CONTACT_NAME",
					"Emergency contact name must contain valid letters."
			);
		}
		String emPhone = PhoneNormalizer.normalizeAndValidate(emPhoneRaw, "Emergency contact number");
		if (emPhone.equals(normalizedTenantPhone)) {
			throw BusinessRuleException.unprocessable(
					"SAME_EMERGENCY_CONTACT",
					"Emergency contact number cannot be the same as the tenant's own mobile number."
			);
		}
		return new EmergencyContact(emName, emPhone);
	}

	private void validateMoveInDate(LocalDate moveInDate) {
		LocalDate maxMoveIn = LocalDate.now(clock).plusYears(1);
		if (moveInDate == null || moveInDate.isBefore(MIN_MOVE_IN_DATE) || moveInDate.isAfter(maxMoveIn)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MOVE_IN_DATE",
					"Move-in date must be between " + MIN_MOVE_IN_DATE + " and " + maxMoveIn + "."
			);
		}
	}

	private Tenant requireTenant(Long id) {
		return tenantRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Tenant", id));
	}

	private static String collapseSpaces(String value) {
		return NameNormalizer.collapseSpacesOrNull(value);
	}

	private static String trimToNull(String value) {
		return NameNormalizer.trimToNull(value);
	}

	private record EmergencyContact(String name, String phone) {
	}
}
