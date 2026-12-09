package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.BillDetailDto;
import com.rizwill.rizwill_apartelle.Dto.BillDto;
import com.rizwill.rizwill_apartelle.Dto.CreateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.OverdueBillsResponse;
import com.rizwill.rizwill_apartelle.Dto.OverdueTenantGroupDto;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.RentSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.VoidBillRequest;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Enum.BillStatus;
import com.rizwill.rizwill_apartelle.Enum.TenantStatus;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillService {

	public static final List<BillStatus> UNPAID_STATUSES = List.of(BillStatus.UNPAID, BillStatus.PARTIAL);
	private static final Pattern BILLING_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
	private static final BigDecimal MAX_MONETARY_AMOUNT = new BigDecimal("99999999.99");

	private final BillRepository billRepository;
	private final PaymentRepository paymentRepository;
	private final TenantRepository tenantRepository;
	private final Clock clock;

	public BillService(
			BillRepository billRepository,
			PaymentRepository paymentRepository,
			TenantRepository tenantRepository,
			Clock clock
	) {
		this.billRepository = billRepository;
		this.paymentRepository = paymentRepository;
		this.tenantRepository = tenantRepository;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public RentSuggestionDto suggestRent(Long tenantId) {
		Tenant tenant = ResourceNotFoundException.requireFound(tenantRepository.findById(tenantId), "Tenant", tenantId);

		Room room = tenant.getRoom();
		if (room == null) {
			throw BusinessRuleException.unprocessable(
					"TENANT_NO_ROOM",
					"Cannot suggest rent because this tenant is not assigned to a room."
			);
		}

		long activeTenantCount = tenantRepository.countByRoomIdAndStatus(room.getId(), TenantStatus.ACTIVE);
		if (activeTenantCount <= 0) {
			throw BusinessRuleException.unprocessable(
					"NO_ACTIVE_TENANTS_IN_ROOM",
					"Cannot suggest rent because there are no active tenants in room " + room.getRoomNumber() + "."
			);
		}

		BigDecimal roomRate = MoneyUtils.scale(room.getMonthlyRate());
		BigDecimal suggestedRent = roomRate.divide(BigDecimal.valueOf(activeTenantCount), 2, RoundingMode.HALF_UP);
		String tenantLabel = activeTenantCount == 1 ? "active tenant" : "active tenants";
		String formula = MoneyUtils.formatPeso(roomRate)
				+ " ÷ " + activeTenantCount + " " + tenantLabel
				+ " = " + MoneyUtils.formatPeso(suggestedRent);

		return new RentSuggestionDto(
				room.getId(),
				room.getRoomNumber(),
				room.getStatus(),
				roomRate,
				activeTenantCount,
				suggestedRent,
				formula
		);
	}

	@Transactional(readOnly = true)
	public PageResponse<BillDto> listBills(
			Long tenantId,
			BillStatus status,
			String billingMonth,
			String search,
			Pageable pageable
	) {
		Specification<Bill> spec = buildBillSpec(tenantId, status, billingMonth, search);
		Page<Bill> page = billRepository.findAll(spec, pageable);
		LocalDate todayPh = LocalDate.now(clock);
		Map<Long, Long> paymentCounts = loadPaymentCounts(page.getContent());

		return PageResponse.from(
				page,
				bill -> BillDto.from(bill, paymentCounts.getOrDefault(bill.getId(), 0L), todayPh)
		);
	}

	@Transactional(readOnly = true)
	public List<BillDto> listPayableBills(String search) {
		List<Bill> bills = billRepository.findByStatusInWithDetails(UNPAID_STATUSES);
		String needle = (search != null && !search.isBlank()) ? search.trim().toLowerCase(Locale.ROOT) : null;
		if (needle != null) {
			bills = bills.stream()
					.filter(b -> (b.getTenant() != null && b.getTenant().getFullName().toLowerCase(Locale.ROOT).contains(needle))
							|| (b.getRoom() != null && b.getRoom().getRoomNumber().toLowerCase(Locale.ROOT).contains(needle))
							|| (b.getBillingMonth() != null && b.getBillingMonth().toLowerCase(Locale.ROOT).contains(needle)))
					.toList();
		}
		LocalDate todayPh = LocalDate.now(clock);
		Map<Long, Long> paymentCounts = loadPaymentCounts(bills);
		return bills.stream()
				.map(b -> BillDto.from(b, paymentCounts.getOrDefault(b.getId(), 0L), todayPh))
				.toList();
	}

	@Transactional(readOnly = true)
	public BillDetailDto getBillDetail(Long id) {
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdWithDetails(id), "Bill", id);

		List<PaymentDto> payments = paymentRepository.findByBillIdWithDetails(id)
				.stream()
				.map(PaymentDto::from)
				.toList();

		BillDto summary = BillDto.from(bill, payments.size(), LocalDate.now(clock));
		return BillDetailDto.from(summary, payments);
	}

	@Transactional
	public BillDto createBill(CreateBillRequest request) {
		String trimmedMonth = request.billingMonth() != null ? request.billingMonth().trim() : "";
		YearMonth billingYm = parseBillingMonth(trimmedMonth);

		Tenant tenant = ResourceNotFoundException.requireFound(
				tenantRepository.findByIdForUpdate(request.tenantId()), "Tenant", request.tenantId()
		);

		Room room = tenant.getRoom();
		if (room == null) {
			throw BusinessRuleException.unprocessable(
					"TENANT_NO_ROOM",
					"Cannot create a bill for a tenant who has no assigned room."
			);
		}

		if (tenant.getMoveInDate() != null) {
			YearMonth moveInYm = YearMonth.from(tenant.getMoveInDate());
			if (billingYm.isBefore(moveInYm)) {
				throw BusinessRuleException.unprocessable(
						"BILL_BEFORE_MOVEIN_MONTH",
						"Cannot create a bill for " + trimmedMonth
								+ " because it is earlier than the tenant's move-in month (" + moveInYm + ")."
				);
			}
		}

		if (tenant.getMoveOutDate() != null) {
			YearMonth moveOutYm = YearMonth.from(tenant.getMoveOutDate());
			if (billingYm.isAfter(moveOutYm)) {
				throw BusinessRuleException.unprocessable(
						"BILL_AFTER_MOVEOUT_MONTH",
						"Cannot create a bill for " + trimmedMonth
								+ " because it is after the tenant's move-out month (" + moveOutYm + ")."
				);
			}
		}

		if (billRepository.existsByTenantIdAndBillingMonthAndStatusNot(tenant.getId(), trimmedMonth, BillStatus.VOIDED)) {
			throw BusinessRuleException.conflict(
					"DUPLICATE_BILL",
					"A bill already exists for " + tenant.getFullName() + " for " + trimmedMonth + "."
			);
		}

		validateDueDate(billingYm, request.dueDate());

		ValidatedCharges charges = validateAndComputeCharges(
				request.rentAmount(),
				request.utilitiesAmount(),
				request.otherChargesAmount()
		);

		Bill bill = new Bill();
		bill.setTenant(tenant);
		bill.setRoom(room);
		bill.setBillingMonth(trimmedMonth);
		applyCharges(bill, charges);
		bill.setPaidAmount(MoneyUtils.scale(BigDecimal.ZERO));
		bill.setBalanceAmount(charges.total());
		bill.setDueDate(request.dueDate());
		bill.setStatus(BillStatus.UNPAID);

		Bill saved = billRepository.save(bill);
		return BillDto.from(saved, 0L, LocalDate.now(clock));
	}

	@Transactional
	public BillDto updateBill(Long id, UpdateBillRequest request) {
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(id), "Bill", id);

		if (bill.getStatus() == BillStatus.VOIDED) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_EDIT_VOIDED_BILL",
					"Voided bills cannot be edited."
			);
		}

		YearMonth billingYm = parseBillingMonth(bill.getBillingMonth());
		validateDueDate(billingYm, request.dueDate());

		ValidatedCharges charges = validateAndComputeCharges(
				request.rentAmount(),
				request.utilitiesAmount(),
				request.otherChargesAmount()
		);

		BigDecimal paidAmount = MoneyUtils.scale(paymentRepository.sumAmountByBillId(bill.getId()));
		if (charges.total().compareTo(paidAmount) < 0) {
			throw BusinessRuleException.unprocessable(
					"TOTAL_BELOW_PAID_AMOUNT",
					"New total (" + MoneyUtils.formatPeso(charges.total())
							+ ") cannot be less than the amount already paid (" + MoneyUtils.formatPeso(paidAmount) + ")."
			);
		}

		BigDecimal newBalance = MoneyUtils.scale(charges.total().subtract(paidAmount));
		BillStatus newStatus = resolveStatus(paidAmount, newBalance);

		applyCharges(bill, charges);
		bill.setPaidAmount(paidAmount);
		bill.setBalanceAmount(newBalance);
		bill.setDueDate(request.dueDate());
		bill.setStatus(newStatus);

		Bill saved = billRepository.save(bill);
		long paymentCount = paymentRepository.countByBillId(saved.getId());
		return BillDto.from(saved, paymentCount, LocalDate.now(clock));
	}

	@Transactional
	public BillDto voidBill(Long id, VoidBillRequest request) {
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(id), "Bill", id);

		if (bill.getStatus() == BillStatus.VOIDED) {
			throw BusinessRuleException.unprocessable(
					"BILL_ALREADY_VOIDED",
					"This bill has already been voided."
			);
		}

		String reason = request != null ? trimToNull(request.reason()) : null;
		if (reason == null) {
			throw BusinessRuleException.unprocessable(
					"VOID_REASON_REQUIRED",
					"A reason is required to void a bill."
			);
		}

		long paymentCount = paymentRepository.countByBillId(bill.getId());
		bill.setStatus(BillStatus.VOIDED);
		bill.setVoidReason(reason);

		Bill saved = billRepository.save(bill);
		return BillDto.from(saved, paymentCount, LocalDate.now(clock));
	}

	@Transactional
	public void deleteBill(Long id) {
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(id), "Bill", id);

		long paymentCount = paymentRepository.countByBillId(bill.getId());
		if (bill.getStatus() != BillStatus.UNPAID
				|| paymentCount > 0
				|| bill.getPaidAmount().compareTo(BigDecimal.ZERO) > 0) {
			throw BusinessRuleException.unprocessable(
					"CANNOT_DELETE_BILL",
					"Only unpaid bills with no payments can be deleted. Void this bill instead."
			);
		}

		billRepository.delete(bill);
	}

	@Transactional(readOnly = true)
	public OverdueBillsResponse getOverdueBills() {
		LocalDate todayPh = LocalDate.now(clock);
		List<Bill> overdueBills = billRepository.findOverdueBills(UNPAID_STATUSES, todayPh);
		Map<Long, Long> paymentCounts = loadPaymentCounts(overdueBills);

		Map<Long, List<Bill>> grouped = new LinkedHashMap<>();
		for (Bill bill : overdueBills) {
			grouped.computeIfAbsent(bill.getTenant().getId(), k -> new ArrayList<>()).add(bill);
		}

		List<OverdueTenantGroupDto> tenantGroups = new ArrayList<>();
		BigDecimal grandTotalUnpaid = MoneyUtils.scale(BigDecimal.ZERO);

		for (List<Bill> tenantBills : grouped.values()) {
			Bill oldestBill = tenantBills.get(0);
			Tenant tenant = oldestBill.getTenant();
			Room displayRoom = tenant.getRoom() != null ? tenant.getRoom() : oldestBill.getRoom();

			BigDecimal tenantUnpaid = MoneyUtils.scale(BigDecimal.ZERO);
			long oldestDaysOverdue = 0L;
			List<BillDto> billDtos = new ArrayList<>(tenantBills.size());

			for (Bill b : tenantBills) {
				BillDto dto = BillDto.from(b, paymentCounts.getOrDefault(b.getId(), 0L), todayPh);
				billDtos.add(dto);
				tenantUnpaid = MoneyUtils.scale(tenantUnpaid.add(b.getBalanceAmount()));
				long days = ChronoUnit.DAYS.between(b.getDueDate(), todayPh);
				if (days > oldestDaysOverdue) {
					oldestDaysOverdue = days;
				}
			}

			billDtos.sort(Comparator.comparingLong(BillDto::daysOverdue).reversed()
					.thenComparing(BillDto::dueDate)
					.thenComparing(BillDto::id));

			grandTotalUnpaid = MoneyUtils.scale(grandTotalUnpaid.add(tenantUnpaid));

			tenantGroups.add(new OverdueTenantGroupDto(
					tenant.getId(),
					tenant.getFullName(),
					tenant.getContactNumber(),
					displayRoom != null ? displayRoom.getId() : null,
					displayRoom != null ? displayRoom.getRoomNumber() : null,
					displayRoom != null ? displayRoom.getStatus() : null,
					tenantUnpaid,
					oldestDaysOverdue,
					billDtos
			));
		}

		tenantGroups.sort(Comparator.comparingLong(OverdueTenantGroupDto::oldestDaysOverdue).reversed()
				.thenComparing(OverdueTenantGroupDto::totalUnpaidAmount, Comparator.reverseOrder())
				.thenComparing(OverdueTenantGroupDto::tenantName, String.CASE_INSENSITIVE_ORDER));

		return new OverdueBillsResponse(
				grandTotalUnpaid,
				overdueBills.size(),
				tenantGroups.size(),
				todayPh,
				tenantGroups
		);
	}

	public static BillStatus resolveStatus(BigDecimal paidAmount, BigDecimal balanceAmount) {
		if (balanceAmount.compareTo(BigDecimal.ZERO) == 0) {
			return BillStatus.PAID;
		}
		if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
			return BillStatus.PARTIAL;
		}
		return BillStatus.UNPAID;
	}

	public Map<Long, Long> loadPaymentCounts(List<Bill> bills) {
		if (bills == null || bills.isEmpty()) {
			return Map.of();
		}
		List<Long> ids = bills.stream().map(Bill::getId).toList();
		Map<Long, Long> counts = new HashMap<>();
		for (Object[] row : paymentRepository.countByBillIdIn(ids)) {
			Long billId = ((Number) row[0]).longValue();
			Long count = ((Number) row[1]).longValue();
			counts.put(billId, count);
		}
		return counts;
	}

	private Specification<Bill> buildBillSpec(Long tenantId, BillStatus status, String billingMonth, String search) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			Join<Bill, Tenant> tenantJoin = root.join("tenant", JoinType.LEFT);
			Join<Bill, Room> roomJoin = root.join("room", JoinType.LEFT);

			SpecUtils.addEqualIfPresent(predicates, cb, tenantJoin.get("id"), tenantId);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("status"), status);
			SpecUtils.addTrimmedEqualIfPresent(predicates, cb, root.get("billingMonth"), billingMonth);
			SpecUtils.addLikeAny(
					predicates, cb, search,
					tenantJoin.get("fullName"),
					roomJoin.get("roomNumber"),
					root.get("billingMonth")
			);
			return SpecUtils.toPredicate(cb, predicates);
		};
	}

	private void applyCharges(Bill bill, ValidatedCharges charges) {
		bill.setRentAmount(charges.rent());
		bill.setUtilitiesAmount(charges.utilities());
		bill.setOtherChargesAmount(charges.other());
		bill.setTotalAmount(charges.total());
	}

	private YearMonth parseBillingMonth(String billingMonth) {
		if (billingMonth == null || !BILLING_MONTH_PATTERN.matcher(billingMonth).matches()) {
			throw BusinessRuleException.unprocessable(
					"INVALID_BILLING_MONTH",
					"Billing month must be in YYYY-MM format (for example, 2026-04)."
			);
		}
		YearMonth ym = YearMonth.parse(billingMonth);
		YearMonth earliest = YearMonth.of(2020, 1);
		YearMonth latest = YearMonth.now(clock).plusMonths(12);
		if (ym.isBefore(earliest) || ym.isAfter(latest)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_BILLING_MONTH",
					"Billing month must be between " + earliest + " and " + latest + "."
			);
		}
		return ym;
	}

	private void validateDueDate(YearMonth billingYm, LocalDate dueDate) {
		LocalDate firstDayOfMonth = billingYm.atDay(1);
		if (dueDate == null || dueDate.isBefore(firstDayOfMonth)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_DUE_DATE",
					"Due date cannot be earlier than the first day of the billing month (" + firstDayOfMonth + ")."
			);
		}
		LocalDate maxDueDate = billingYm.plusMonths(3).atEndOfMonth();
		if (dueDate.isAfter(maxDueDate)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_DUE_DATE",
					"Due date cannot be more than 3 months after the billing month."
			);
		}
	}

	private ValidatedCharges validateAndComputeCharges(
			BigDecimal rawRent,
			BigDecimal rawUtilities,
			BigDecimal rawOther
	) {
		if (rawRent != null && rawRent.compareTo(MAX_MONETARY_AMOUNT) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Rent amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_AMOUNT) + "."
			);
		}
		if (rawUtilities != null && rawUtilities.compareTo(MAX_MONETARY_AMOUNT) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Utilities amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_AMOUNT) + "."
			);
		}
		if (rawOther != null && rawOther.compareTo(MAX_MONETARY_AMOUNT) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Other charges amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_AMOUNT) + "."
			);
		}

		BigDecimal rent = MoneyUtils.scale(rawRent);
		BigDecimal utilities = MoneyUtils.scale(rawUtilities);
		BigDecimal other = MoneyUtils.scale(rawOther);

		if (rent.signum() < 0 || utilities.signum() < 0 || other.signum() < 0) {
			throw BusinessRuleException.unprocessable(
					"NEGATIVE_CHARGE",
					"Bill charge amounts cannot be negative."
			);
		}

		BigDecimal total = MoneyUtils.scale(rent.add(utilities).add(other));
		if (!MoneyUtils.isPositive(total)) {
			throw BusinessRuleException.unprocessable(
					"NON_POSITIVE_BILL_TOTAL",
					"Total bill amount must be greater than ₱0.00."
			);
		}
		if (total.compareTo(MAX_MONETARY_AMOUNT) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Total bill amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_AMOUNT) + "."
			);
		}

		return new ValidatedCharges(rent, utilities, other, total);
	}

	private String trimToNull(String value) {
		return NameNormalizer.trimToNull(value);
	}

	private record ValidatedCharges(
			BigDecimal rent,
			BigDecimal utilities,
			BigDecimal other,
			BigDecimal total
	) {
	}
}
