package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Dto.CreateRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.RoomDto;
import com.rizwill.rizwill_apartelle.Dto.TenantSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateRoomStatusRequest;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;

@Service
public class RoomService {

	public static final int MAX_CAPACITY = 20;
	public static final BigDecimal MAX_MONTHLY_RATE = new BigDecimal("500000.00");

	private static final Pattern LEADING_ROOM_PREFIX = Pattern.compile("^(?:ROOM|RM\\.?)\\s+");
	private static final Pattern VALID_ROOM_NUMBER_CHARS = Pattern.compile("^[A-Za-z0-9\\s\\-./]+$");
	private static final Pattern HAS_ALNUM = Pattern.compile(".*[A-Za-z0-9].*");

	private final RoomRepository roomRepository;
	private final TenantRepository tenantRepository;

	public RoomService(RoomRepository roomRepository, TenantRepository tenantRepository) {
		this.roomRepository = roomRepository;
		this.tenantRepository = tenantRepository;
	}

	/**
	 * Normalizes a room number for uniqueness comparison:
	 * trims, collapses consecutive whitespace into a single space, uppercases,
	 * and strips an optional leading "ROOM " or "RM. " / "RM " prefix.
	 */
	public static String normalizeRoomNumber(String raw) {
		String collapsed = NameNormalizer.normalizeWhitespace(raw).toUpperCase(Locale.ROOT);
		if (collapsed.isEmpty()) {
			return "";
		}
		String stripped = LEADING_ROOM_PREFIX.matcher(collapsed).replaceFirst("");
		return stripped.isEmpty() ? collapsed : stripped;
	}

	private static String cleanRoomNumberDisplay(String raw) {
		return NameNormalizer.normalizeWhitespace(raw);
	}

	@Transactional(readOnly = true)
	public PageResponse<RoomDto> listRooms(RoomStatus status, RoomType type, String search, Pageable pageable) {
		Specification<Room> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (status != null) {
				predicates.add(cb.equal(root.get("status"), status));
			}
			if (type != null) {
				predicates.add(cb.equal(root.get("type"), type));
			}
			if (search != null && !search.isBlank()) {
				String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
				predicates.add(cb.or(
						cb.like(cb.lower(root.get("roomNumber")), pattern),
						cb.like(cb.lower(root.get("notes")), pattern)
				));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};

		Page<Room> page = roomRepository.findAll(spec, pageable);
		Map<Long, Long> activeCounts = loadActiveTenantCounts();
		return PageResponse.from(page, room -> RoomDto.from(room, activeCounts.getOrDefault(room.getId(), 0L)));
	}

	@Transactional(readOnly = true)
	public List<RoomDto> listAllRooms() {
		List<Room> rooms = roomRepository.findAllByOrderByRoomNumberAsc();
		Map<Long, Long> activeCounts = loadActiveTenantCounts();
		return rooms.stream()
				.map(room -> RoomDto.from(room, activeCounts.getOrDefault(room.getId(), 0L)))
				.toList();
	}

	@Transactional(readOnly = true)
	public RoomDto getRoom(Long id) {
		Room room = roomRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Room", id));
		List<TenantSummaryDto> occupants = tenantRepository
				.findByRoomIdAndStatusOrderByFullNameAsc(room.getId(), TenantStatus.ACTIVE)
				.stream()
				.map(TenantSummaryDto::from)
				.toList();
		return RoomDto.from(room, occupants.size(), occupants);
	}

	@Transactional
	public RoomDto createRoom(CreateRoomRequest request) {
		String displayRoomNumber = cleanRoomNumberDisplay(request.roomNumber());
		String normalized = normalizeRoomNumber(request.roomNumber());
		validateRoomNumber(displayRoomNumber, normalized);
		validateCapacityAndRate(request.capacity(), request.monthlyRate());

		if (roomRepository.existsByNormalizedRoomNumber(normalized)) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_ROOM_NUMBER",
					"Room \"" + displayRoomNumber + "\" already exists."
			);
		}

		Room room = new Room();
		room.setRoomNumber(displayRoomNumber);
		room.setNormalizedRoomNumber(normalized);
		room.setType(request.type());
		room.setCapacity(request.capacity());
		room.setMonthlyRate(MoneyUtils.scale(request.monthlyRate()));
		room.setStatus(RoomStatus.AVAILABLE);
		room.setNotes(trimToNull(request.notes()));

		Room saved = roomRepository.save(room);
		return RoomDto.from(saved, 0L, List.of());
	}

	@Transactional
	public RoomDto updateRoom(Long id, UpdateRoomRequest request) {
		Room room = roomRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new ResourceNotFoundException("Room", id));

		String displayRoomNumber = cleanRoomNumberDisplay(request.roomNumber());
		String normalized = normalizeRoomNumber(request.roomNumber());
		validateRoomNumber(displayRoomNumber, normalized);
		validateCapacityAndRate(request.capacity(), request.monthlyRate());

		if (roomRepository.existsByNormalizedRoomNumberAndIdNot(normalized, room.getId())) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_ROOM_NUMBER",
					"Another room already uses number \"" + displayRoomNumber + "\"."
			);
		}

		List<Tenant> activeTenants = tenantRepository.findByRoomIdAndStatusOrderByFullNameAsc(
				room.getId(),
				TenantStatus.ACTIVE
		);
		int activeCount = activeTenants.size();
		if (request.capacity() < activeCount) {
			throw BusinessRuleException.unprocessable(
					"CAPACITY_BELOW_OCCUPANTS",
					"Room capacity cannot be lowered below the current number of active tenants (" + activeCount + ").",
					Map.of("activeTenantCount", activeCount, "requestedCapacity", request.capacity())
			);
		}

		room.setRoomNumber(displayRoomNumber);
		room.setNormalizedRoomNumber(normalized);
		room.setType(request.type());
		room.setCapacity(request.capacity());
		room.setMonthlyRate(MoneyUtils.scale(request.monthlyRate()));
		room.setNotes(trimToNull(request.notes()));

		// Automatically recalculate AVAILABLE <-> OCCUPIED if room is not UNAVAILABLE
		recalculateOccupancyStatus(room, activeCount);

		Room saved = roomRepository.save(room);
		List<TenantSummaryDto> occupants = activeTenants.stream().map(TenantSummaryDto::from).toList();
		return RoomDto.from(saved, activeCount, occupants);
	}

	@Transactional
	public RoomDto updateRoomStatus(Long id, UpdateRoomStatusRequest request) {
		Room room = roomRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new ResourceNotFoundException("Room", id));

		RoomStatus targetStatus = request.status();
		if (targetStatus == RoomStatus.OCCUPIED) {
			throw BusinessRuleException.unprocessable(
					"MANUAL_OCCUPIED_NOT_ALLOWED",
					"Room status cannot be manually set to OCCUPIED. Occupancy is managed automatically through tenant assignments."
			);
		}

		List<Tenant> activeTenants = tenantRepository.findByRoomIdAndStatusOrderByFullNameAsc(
				room.getId(),
				TenantStatus.ACTIVE
		);
		int activeCount = activeTenants.size();

		if (targetStatus == RoomStatus.UNAVAILABLE) {
			if (activeCount > 0) {
				throw BusinessRuleException.unprocessable(
						"ROOM_HAS_ACTIVE_TENANTS",
						"Cannot mark room as unavailable while it has " + activeCount + " active tenant(s).",
						Map.of("activeTenantCount", activeCount)
				);
			}
			room.setStatus(RoomStatus.UNAVAILABLE);
		} else if (targetStatus == RoomStatus.AVAILABLE) {
			if (activeCount >= room.getCapacity()) {
				throw BusinessRuleException.unprocessable(
						"ROOM_AT_CAPACITY",
						"Room is currently at full capacity (" + activeCount + "/" + room.getCapacity() + ") and cannot be marked available."
				);
			}
			room.setStatus(RoomStatus.AVAILABLE);
		}

		Room saved = roomRepository.save(room);
		List<TenantSummaryDto> occupants = activeTenants.stream().map(TenantSummaryDto::from).toList();
		return RoomDto.from(saved, activeCount, occupants);
	}

	/**
	 * Recalculates AVAILABLE <-> OCCUPIED based on active tenant count vs room capacity.
	 * Preserves UNAVAILABLE status when the room has zero active tenants.
	 */
	public static void recalculateOccupancyStatus(Room room, long activeTenantCount) {
		if (room.getStatus() == RoomStatus.UNAVAILABLE && activeTenantCount == 0) {
			return;
		}
		if (activeTenantCount >= room.getCapacity()) {
			room.setStatus(RoomStatus.OCCUPIED);
		} else {
			room.setStatus(RoomStatus.AVAILABLE);
		}
	}

	private void validateRoomNumber(String displayRoomNumber, String normalized) {
		if (displayRoomNumber.isEmpty() || normalized.isEmpty()) {
			throw BusinessRuleException.unprocessable("INVALID_ROOM_NUMBER", "Room number is required.");
		}
		if (displayRoomNumber.length() > 30) {
			throw BusinessRuleException.unprocessable(
					"INVALID_ROOM_NUMBER",
					"Room number must not exceed 30 characters."
			);
		}
		if (!VALID_ROOM_NUMBER_CHARS.matcher(displayRoomNumber).matches()
				|| !HAS_ALNUM.matcher(displayRoomNumber).matches()) {
			throw BusinessRuleException.unprocessable(
					"INVALID_ROOM_NUMBER",
					"Room number may only contain letters, digits, spaces, hyphens, periods, and slashes."
			);
		}
	}

	private void validateCapacityAndRate(Integer capacity, BigDecimal monthlyRate) {
		if (capacity == null || capacity <= 0) {
			throw BusinessRuleException.unprocessable(
					"INVALID_CAPACITY",
					"Room capacity must be greater than zero."
			);
		}
		if (capacity > MAX_CAPACITY) {
			throw BusinessRuleException.unprocessable(
					"INVALID_CAPACITY",
					"Room capacity cannot exceed " + MAX_CAPACITY + " beds."
			);
		}
		if (monthlyRate == null || !MoneyUtils.isPositive(monthlyRate)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MONTHLY_RATE",
					"Monthly rate must be greater than zero."
			);
		}
		if (MoneyUtils.scale(monthlyRate).compareTo(MAX_MONTHLY_RATE) > 0) {
			throw BusinessRuleException.unprocessable(
					"INVALID_MONTHLY_RATE",
					"Monthly rate cannot exceed ₱500,000.00."
			);
		}
	}

	private Map<Long, Long> loadActiveTenantCounts() {
		Map<Long, Long> counts = new HashMap<>();
		for (Object[] row : tenantRepository.countByRoomGroupedAndStatus(TenantStatus.ACTIVE)) {
			Long roomId = (Long) row[0];
			Long count = (Long) row[1];
			if (roomId != null && count != null) {
				counts.put(roomId, count);
			}
		}
		return counts;
	}

	private static String trimToNull(String value) {
		return NameNormalizer.trimToNull(value);
	}
}
