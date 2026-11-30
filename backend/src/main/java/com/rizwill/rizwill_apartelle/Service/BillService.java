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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.rizwill.rizwill_apartelle.Common.AuditMapBuilder;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.CsvUtils;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Dto.BillDetailDto;
import com.rizwill.rizwill_apartelle.Dto.BillDto;
import com.rizwill.rizwill_apartelle.Dto.BulkBillItemRequest;
import com.rizwill.rizwill_apartelle.Dto.BulkBillPreviewDto;
import com.rizwill.rizwill_apartelle.Dto.BulkBillPreviewItemDto;
import com.rizwill.rizwill_apartelle.Dto.BulkCreateBillsRequest;
import com.rizwill.rizwill_apartelle.Dto.BulkCreateBillsResponse;
import com.rizwill.rizwill_apartelle.Dto.CreateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.OverdueBillsResponse;
import com.rizwill.rizwill_apartelle.Dto.OverdueTenantGroupDto;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.RentSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.VoidBillRequest;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillService {

	public static final List<BillStatus> UNPAID_STATUSES = List.of(BillStatus.UNPAID, BillStatus.PARTIAL);
	private static final Pattern BILLING_MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
	private static final int MAX_CSV_EXPORT_ROWS = 10_000;
	private static final BigDecimal MAX_MONETARY_OR_READING = new BigDecimal("99999999.99");
	private static final BigDecimal MAX_UTILITY_RATE = new BigDecimal("9999.9999");

	private final BillRepository billRepository;
	private final PaymentRepository paymentRepository;
	private final TenantRepository tenantRepository;
	private final AppSettingService appSettingService;
	private final AuditService auditService;
	private final Clock clock;

	public BillService(
			BillRepository billRepository,
			PaymentRepository paymentRepository,
			TenantRepository tenantRepository,
			AppSettingService appSettingService,
			AuditService auditService,
			Clock clock
	) {
		this.billRepository = billRepository;
		this.paymentRepository = paymentRepository;
		this.tenantRepository = tenantRepository;
		this.appSettingService = appSettingService;
		this.auditService = auditService;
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
	public BulkBillPreviewDto getBulkBillPreview(String billingMonth, LocalDate dueDate) {
		String trimmedMonth = billingMonth != null ? billingMonth.trim() : "";
		YearMonth billingYm = parseBillingMonth(trimmedMonth);
		int configuredDueDay = appSettingService.getDefaultBillDueDay();
		LocalDate defaultDueDate = dueDate != null
				? dueDate
				: billingYm.atDay(Math.min(Math.max(configuredDueDay, 1), billingYm.lengthOfMonth()));
		BigDecimal defaultElectricityRate = appSettingService.getDefaultElectricityRate();
		BigDecimal defaultWaterRate = appSettingService.getDefaultWaterRate();

		List<Tenant> activeTenants = new ArrayList<>(tenantRepository.findByStatusWithRoom(TenantStatus.ACTIVE));
		activeTenants.sort(
				Comparator.comparing(
						(Tenant t) -> t.getRoom() != null ? t.getRoom().getRoomNumber() : null,
						Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)
				).thenComparing(Tenant::getFullName, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(Tenant::getId)
		);

		Set<Long> alreadyBilledTenantIds = new HashSet<>(
				billRepository.findBilledTenantIdsForMonth(trimmedMonth, BillStatus.VOIDED)
		);

		Map<Long, BigDecimal> lastElecReadingByTenant = new HashMap<>();
		Map<Long, BigDecimal> lastWaterReadingByTenant = new HashMap<>();
		if (!activeTenants.isEmpty()) {
			Map<Long, Long> currentRoomIdByTenant = new HashMap<>();
			List<Long> activeTenantIds = new ArrayList<>(activeTenants.size());
			for (Tenant t : activeTenants) {
				activeTenantIds.add(t.getId());
				if (t.getRoom() != null) {
					currentRoomIdByTenant.put(t.getId(), t.getRoom().getId());
				}
			}
			for (Bill priorBill : billRepository.findLatestNonVoidedForTenants(activeTenantIds, BillStatus.VOIDED, trimmedMonth)) {
				Long tid = priorBill.getTenant().getId();
				Long expectedRoomId = currentRoomIdByTenant.get(tid);
				Long billRoomId = priorBill.getRoom() != null ? priorBill.getRoom().getId() : null;
				if (expectedRoomId == null || !expectedRoomId.equals(billRoomId)) {
					continue;
				}
				if (!lastElecReadingByTenant.containsKey(tid) && priorBill.getElectricityCurrReading() != null) {
					lastElecReadingByTenant.put(tid, priorBill.getElectricityCurrReading());
				}
				if (!lastWaterReadingByTenant.containsKey(tid) && priorBill.getWaterCurrReading() != null) {
					lastWaterReadingByTenant.put(tid, priorBill.getWaterCurrReading());
				}
			}
		}

		Map<Long, Long> activeCountByRoom = new HashMap<>();
		for (Object[] row : tenantRepository.countByRoomGroupedAndStatus(TenantStatus.ACTIVE)) {
			Long roomId = ((Number) row[0]).longValue();
			Long count = ((Number) row[1]).longValue();
			activeCountByRoom.put(roomId, count);
		}

		List<BulkBillPreviewItemDto> items = new ArrayList<>(activeTenants.size());
		int eligibleCount = 0;
		int skippedCount = 0;

		for (Tenant tenant : activeTenants) {
			Room room = tenant.getRoom();
			if (room == null) {
				skippedCount++;
				items.add(new BulkBillPreviewItemDto(
						tenant.getId(),
						tenant.getFullName(),
						tenant.getContactNumber(),
						null,
						null,
						null,
						null,
						0L,
						false,
						"No room assigned",
						null,
						null,
						null,
						null
				));
				continue;
			}

			long activeCount = Math.max(1L, activeCountByRoom.getOrDefault(room.getId(), 1L));
			BigDecimal roomRate = MoneyUtils.scale(room.getMonthlyRate());

			if (tenant.getMoveInDate() != null && billingYm.isBefore(YearMonth.from(tenant.getMoveInDate()))) {
				skippedCount++;
				items.add(new BulkBillPreviewItemDto(
						tenant.getId(),
						tenant.getFullName(),
						tenant.getContactNumber(),
						room.getId(),
						room.getRoomNumber(),
						room.getStatus(),
						roomRate,
						activeCount,
						false,
						"Moved in after " + trimmedMonth,
						null,
						null,
						null,
						null
				));
				continue;
			}

			if (alreadyBilledTenantIds.contains(tenant.getId())) {
				skippedCount++;
				items.add(new BulkBillPreviewItemDto(
						tenant.getId(),
						tenant.getFullName(),
						tenant.getContactNumber(),
						room.getId(),
						room.getRoomNumber(),
						room.getStatus(),
						roomRate,
						activeCount,
						false,
						"Already billed for " + trimmedMonth,
						null,
						null,
						null,
						null
				));
				continue;
			}

			BigDecimal suggestedRent = roomRate.divide(BigDecimal.valueOf(activeCount), 2, RoundingMode.HALF_UP);
			String tenantLabel = activeCount == 1 ? "active tenant" : "active tenants";
			String formula = MoneyUtils.formatPeso(roomRate)
					+ " ÷ " + activeCount + " " + tenantLabel
					+ " = " + MoneyUtils.formatPeso(suggestedRent);

			eligibleCount++;
			items.add(new BulkBillPreviewItemDto(
					tenant.getId(),
					tenant.getFullName(),
					tenant.getContactNumber(),
					room.getId(),
					room.getRoomNumber(),
					room.getStatus(),
					roomRate,
					activeCount,
					true,
					null,
					suggestedRent,
					formula,
					lastElecReadingByTenant.get(tenant.getId()),
					lastWaterReadingByTenant.get(tenant.getId())
			));
		}

		return new BulkBillPreviewDto(
				trimmedMonth,
				defaultDueDate,
				eligibleCount,
				skippedCount,
				defaultElectricityRate,
				defaultWaterRate,
				items
		);
	}

	@Transactional
	public BulkCreateBillsResponse bulkCreateBills(BulkCreateBillsRequest request) {
		if (request == null || request.items() == null || request.items().isEmpty()) {
			throw BusinessRuleException.unprocessable(
					"EMPTY_BULK_ITEMS",
					"Select at least one tenant to generate bills."
			);
		}
		String trimmedMonth = request.billingMonth() != null ? request.billingMonth().trim() : "";
		YearMonth billingYm = parseBillingMonth(trimmedMonth);
		validateDueDate(billingYm, request.dueDate());

		Set<Long> seenTenantIds = new HashSet<>();
		for (BulkBillItemRequest item : request.items()) {
			if (!seenTenantIds.add(item.tenantId())) {
				throw BusinessRuleException.conflict(
						"DUPLICATE_BILL",
						"Duplicate tenant selected in the same bulk billing batch."
				);
			}
		}

		// Lock tenants in deterministic ascending ID order to avoid deadlocks across concurrent batches
		List<BulkBillItemRequest> sortedItems = new ArrayList<>(request.items());
		sortedItems.sort(Comparator.comparing(BulkBillItemRequest::tenantId));

		List<BillDto> createdBills = new ArrayList<>(sortedItems.size());
		BigDecimal totalBilled = MoneyUtils.scale(BigDecimal.ZERO);

		for (BulkBillItemRequest item : sortedItems) {
			CreateBillRequest single = new CreateBillRequest(
					item.tenantId(),
					trimmedMonth,
					item.rentAmount(),
					item.utilitiesAmount(),
					item.electricityAmount(),
					item.electricityPrevReading(),
					item.electricityCurrReading(),
					item.electricityRate(),
					item.waterAmount(),
					item.waterPrevReading(),
					item.waterCurrReading(),
					item.waterRate(),
					item.otherChargesAmount(),
					item.otherChargesDescription(),
					request.dueDate(),
					item.notes()
			);
			BillDto created = createBill(single);
			createdBills.add(created);
			totalBilled = MoneyUtils.scale(totalBilled.add(created.totalAmount()));
		}

		return new BulkCreateBillsResponse(trimmedMonth, createdBills.size(), totalBilled, createdBills);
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
	public byte[] exportBillsCsv(Long tenantId, BillStatus status, String billingMonth, String search) {
		Specification<Bill> spec = buildBillSpec(tenantId, status, billingMonth, search);
		Sort sort = Sort.by(Sort.Order.desc("billingMonth"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
		List<Bill> bills = billRepository.findAll(spec, PageRequest.of(0, MAX_CSV_EXPORT_ROWS + 1, sort)).getContent();
		if (bills.size() > MAX_CSV_EXPORT_ROWS) {
			throw BusinessRuleException.unprocessable(
					"EXPORT_LIMIT_EXCEEDED",
					"Bills CSV export cannot exceed " + MAX_CSV_EXPORT_ROWS + " rows. Narrow your filters and try again."
			);
		}
		LocalDate todayPh = LocalDate.now(clock);
		Map<Long, Long> paymentCounts = loadPaymentCounts(bills);

		return CsvUtils.writeCsv(
				new Object[] {
						"Bill ID", "Billing Month", "Tenant", "Room", "Status", "Overdue", "Days Overdue",
						"Due Date", "Rent", "Electricity", "Water", "Utilities Total", "Other Charges",
						"Other Description", "Total Amount", "Paid Amount", "Balance", "Payments", "Notes"
				},
				bills,
				b -> {
					BillDto dto = BillDto.from(b, paymentCounts.getOrDefault(b.getId(), 0L), todayPh);
					return new Object[] {
							dto.id(), dto.billingMonth(), dto.tenantName(), dto.roomNumber(), dto.status(),
							dto.overdue() ? "YES" : "NO", dto.daysOverdue(), dto.dueDate(),
							dto.rentAmount(), dto.electricityAmount(), dto.waterAmount(), dto.utilitiesAmount(),
							dto.otherChargesAmount(), dto.otherChargesDescription(),
							dto.totalAmount(), dto.paidAmount(), dto.balanceAmount(),
							dto.paymentCount(), dto.notes()
					};
				}
		);
	}

	@Transactional(readOnly = true)
	public byte[] exportOverdueBillsCsv() {
		LocalDate todayPh = LocalDate.now(clock);
		List<Bill> overdueBills = billRepository.findOverdueBills(UNPAID_STATUSES, todayPh);
		if (overdueBills.size() > MAX_CSV_EXPORT_ROWS) {
			throw BusinessRuleException.unprocessable(
					"EXPORT_LIMIT_EXCEEDED",
					"Overdue bills CSV export cannot exceed " + MAX_CSV_EXPORT_ROWS + " rows."
			);
		}
		Map<Long, Long> paymentCounts = loadPaymentCounts(overdueBills);

		return CsvUtils.writeCsv(
				new Object[] {
						"Bill ID", "Tenant", "Contact Number", "Room", "Billing Month", "Due Date",
						"Days Overdue", "Status", "Total Amount", "Paid Amount", "Balance Amount"
				},
				overdueBills,
				b -> {
					BillDto dto = BillDto.from(b, paymentCounts.getOrDefault(b.getId(), 0L), todayPh);
					return new Object[] {
							dto.id(), dto.tenantName(), dto.tenantContactNumber(), dto.roomNumber(),
							dto.billingMonth(), dto.dueDate(), dto.daysOverdue(), dto.status(),
							dto.totalAmount(), dto.paidAmount(), dto.balanceAmount()
					};
				}
		);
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
				request.electricityAmount(),
				request.electricityPrevReading(),
				request.electricityCurrReading(),
				request.electricityRate(),
				request.waterAmount(),
				request.waterPrevReading(),
				request.waterCurrReading(),
				request.waterRate(),
				request.otherChargesAmount(),
				request.otherChargesDescription()
		);

		User actor = SecurityUtils.currentUser();

		Bill bill = new Bill();
		bill.setTenant(tenant);
		bill.setRoom(room);
		bill.setBillingMonth(trimmedMonth);
		applyCharges(bill, charges);
		bill.setPaidAmount(MoneyUtils.scale(BigDecimal.ZERO));
		bill.setBalanceAmount(charges.total());
		bill.setDueDate(request.dueDate());
		bill.setNotes(trimToNull(request.notes()));
		bill.setStatus(BillStatus.UNPAID);
		bill.setCreatedBy(actor);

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
				request.electricityAmount(),
				request.electricityPrevReading(),
				request.electricityCurrReading(),
				request.electricityRate(),
				request.waterAmount(),
				request.waterPrevReading(),
				request.waterCurrReading(),
				request.waterRate(),
				request.otherChargesAmount(),
				request.otherChargesDescription()
		);

		BigDecimal paidAmount = MoneyUtils.scale(paymentRepository.sumAmountByBillId(bill.getId()));
		if (charges.total().compareTo(paidAmount) < 0) {
			throw BusinessRuleException.unprocessable(
					"TOTAL_BELOW_PAID_AMOUNT",
					"New total (" + MoneyUtils.formatPeso(charges.total())
							+ ") cannot be less than the amount already paid (" + MoneyUtils.formatPeso(paidAmount) + ")."
			);
		}

		Map<String, Object> oldValues = snapshotBillForAudit(bill);

		BigDecimal newBalance = MoneyUtils.scale(charges.total().subtract(paidAmount));
		BillStatus newStatus = resolveStatus(paidAmount, newBalance);

		applyCharges(bill, charges);
		bill.setPaidAmount(paidAmount);
		bill.setBalanceAmount(newBalance);
		bill.setDueDate(request.dueDate());
		bill.setNotes(trimToNull(request.notes()));
		bill.setStatus(newStatus);

		Bill saved = billRepository.save(bill);
		Map<String, Object> newValues = snapshotBillForAudit(saved);

		auditService.record(
				AuditAction.BILL_EDIT,
				AuditEntityType.BILL,
				saved.getId(),
				"Edited bill #" + saved.getId() + " for " + saved.getTenant().getFullName()
						+ " (" + saved.getBillingMonth() + "): total " + MoneyUtils.formatPeso(saved.getTotalAmount()),
				oldValues,
				newValues
		);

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
		boolean hasPayments = paymentCount > 0 || bill.getPaidAmount().compareTo(BigDecimal.ZERO) > 0;
		String handlingNote = request != null ? trimToNull(request.paymentHandlingNote()) : null;
		if (hasPayments && handlingNote == null) {
			throw BusinessRuleException.unprocessable(
					"VOID_PAYMENT_HANDLING_NOTE_REQUIRED",
					"This bill has recorded payments. Please explain how the paid money will be handled (e.g. refunded or credited)."
			);
		}

		Map<String, Object> oldValues = snapshotBillForAudit(bill);

		User actor = SecurityUtils.currentUser();
		bill.setStatus(BillStatus.VOIDED);
		bill.setVoidReason(reason);
		bill.setVoidPaymentHandlingNote(handlingNote);
		bill.setVoidedAt(clock.instant());
		bill.setVoidedBy(actor);

		Bill saved = billRepository.save(bill);

		Map<String, Object> newValues = AuditMapBuilder.of()
				.put("status", saved.getStatus().name())
				.put("voidReason", saved.getVoidReason())
				.put("voidPaymentHandlingNote", saved.getVoidPaymentHandlingNote())
				.put("paidAmountPreserved", saved.getPaidAmount())
				.put("paymentCountPreserved", paymentCount)
				.build();

		auditService.record(
				AuditAction.BILL_VOID,
				AuditEntityType.BILL,
				saved.getId(),
				"Voided bill #" + saved.getId() + " for " + saved.getTenant().getFullName()
						+ " (" + saved.getBillingMonth() + "). Reason: " + reason,
				oldValues,
				newValues
		);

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

		Map<String, Object> oldValues = snapshotBillForAudit(bill);
		oldValues.put("tenantId", bill.getTenant().getId());
		oldValues.put("tenantName", bill.getTenant().getFullName());
		oldValues.put("roomNumber", bill.getRoom().getRoomNumber());
		oldValues.put("billingMonth", bill.getBillingMonth());

		Long billId = bill.getId();
		String tenantName = bill.getTenant().getFullName();
		String billingMonth = bill.getBillingMonth();

		billRepository.delete(bill);

		auditService.record(
				AuditAction.BILL_DELETE,
				AuditEntityType.BILL,
				billId,
				"Deleted unpaid bill #" + billId + " for " + tenantName + " (" + billingMonth + ")",
				oldValues,
				null
		);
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
					root.get("billingMonth"),
					root.get("notes"),
					root.get("otherChargesDescription")
			);
			return SpecUtils.toPredicate(cb, predicates);
		};
	}

	private void applyCharges(Bill bill, ValidatedCharges charges) {
		bill.setRentAmount(charges.rent());
		bill.setUtilitiesAmount(charges.utilities());
		bill.setElectricityAmount(charges.electricity().amount());
		bill.setElectricityPrevReading(charges.electricity().prevReading());
		bill.setElectricityCurrReading(charges.electricity().currReading());
		bill.setElectricityRate(charges.electricity().rate());
		bill.setWaterAmount(charges.water().amount());
		bill.setWaterPrevReading(charges.water().prevReading());
		bill.setWaterCurrReading(charges.water().currReading());
		bill.setWaterRate(charges.water().rate());
		bill.setOtherChargesAmount(charges.other());
		bill.setOtherChargesDescription(charges.otherDescription());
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

	private ResolvedUtility resolveUtilityComponent(
			String label,
			BigDecimal rawAmount,
			BigDecimal prevReading,
			BigDecimal currReading,
			BigDecimal rate
	) {
		boolean anyMeterField = prevReading != null || currReading != null || rate != null;
		if (anyMeterField) {
			if (prevReading == null || currReading == null || rate == null) {
				throw BusinessRuleException.unprocessable(
						"INCOMPLETE_METER_READING",
						"Provide previous reading, current reading, and rate together for " + label + "."
				);
			}
			if (prevReading.signum() < 0 || currReading.signum() < 0 || rate.signum() < 0) {
				throw BusinessRuleException.unprocessable(
						"INVALID_METER_READING",
						capitalize(label) + " meter readings and rate cannot be negative."
				);
			}
			if (prevReading.compareTo(MAX_MONETARY_OR_READING) > 0 || currReading.compareTo(MAX_MONETARY_OR_READING) > 0) {
				throw BusinessRuleException.unprocessable(
						"INVALID_METER_READING",
						capitalize(label) + " meter readings cannot exceed " + MAX_MONETARY_OR_READING + "."
				);
			}
			if (rate.compareTo(MAX_UTILITY_RATE) > 0) {
				throw BusinessRuleException.unprocessable(
						"INVALID_METER_READING",
						capitalize(label) + " rate cannot exceed " + MAX_UTILITY_RATE + "."
				);
			}
			if (currReading.compareTo(prevReading) < 0) {
				throw BusinessRuleException.unprocessable(
						"INVALID_METER_READING",
						"Current " + label + " reading cannot be lower than the previous reading."
				);
			}
			BigDecimal scaledPrev = MoneyUtils.scale(prevReading);
			BigDecimal scaledCurr = MoneyUtils.scale(currReading);
			BigDecimal scaledRate = rate.setScale(4, RoundingMode.HALF_UP);
			BigDecimal computed = MoneyUtils.scale(scaledCurr.subtract(scaledPrev).multiply(scaledRate));
			if (computed.compareTo(MAX_MONETARY_OR_READING) > 0) {
				throw BusinessRuleException.unprocessable(
						"AMOUNT_TOO_LARGE",
						capitalize(label) + " computed charge cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
				);
			}
			return new ResolvedUtility(true, computed, scaledPrev, scaledCurr, scaledRate);
		}

		if (rawAmount != null) {
			if (rawAmount.compareTo(MAX_MONETARY_OR_READING) > 0) {
				throw BusinessRuleException.unprocessable(
						"AMOUNT_TOO_LARGE",
						capitalize(label) + " amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
				);
			}
			BigDecimal scaled = MoneyUtils.scale(rawAmount);
			if (scaled.signum() < 0) {
				throw BusinessRuleException.unprocessable(
						"NEGATIVE_CHARGE",
						capitalize(label) + " amount cannot be negative."
				);
			}
			return new ResolvedUtility(true, scaled, null, null, null);
		}

		return new ResolvedUtility(false, null, null, null, null);
	}

	private ValidatedCharges validateAndComputeCharges(
			BigDecimal rawRent,
			BigDecimal rawUtilities,
			BigDecimal electricityAmount,
			BigDecimal electricityPrev,
			BigDecimal electricityCurr,
			BigDecimal electricityRate,
			BigDecimal waterAmount,
			BigDecimal waterPrev,
			BigDecimal waterCurr,
			BigDecimal waterRate,
			BigDecimal rawOther,
			String rawOtherDescription
	) {
		if (rawRent != null && rawRent.compareTo(MAX_MONETARY_OR_READING) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Rent amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
			);
		}
		if (rawOther != null && rawOther.compareTo(MAX_MONETARY_OR_READING) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Other charges amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
			);
		}

		BigDecimal rent = MoneyUtils.scale(rawRent);
		BigDecimal other = MoneyUtils.scale(rawOther);

		ResolvedUtility electricity = resolveUtilityComponent(
				"electricity", electricityAmount, electricityPrev, electricityCurr, electricityRate
		);
		ResolvedUtility water = resolveUtilityComponent(
				"water", waterAmount, waterPrev, waterCurr, waterRate
		);

		BigDecimal utilities;
		if (electricity.present() || water.present()) {
			BigDecimal e = electricity.amount() != null ? electricity.amount() : BigDecimal.ZERO;
			BigDecimal w = water.amount() != null ? water.amount() : BigDecimal.ZERO;
			utilities = MoneyUtils.scale(e.add(w));
		} else {
			if (rawUtilities != null && rawUtilities.compareTo(MAX_MONETARY_OR_READING) > 0) {
				throw BusinessRuleException.unprocessable(
						"AMOUNT_TOO_LARGE",
						"Utilities amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
				);
			}
			utilities = MoneyUtils.scale(rawUtilities);
		}

		if (rent.signum() < 0 || utilities.signum() < 0 || other.signum() < 0) {
			throw BusinessRuleException.unprocessable(
					"NEGATIVE_CHARGE",
					"Bill charge amounts cannot be negative."
			);
		}
		if (utilities.compareTo(MAX_MONETARY_OR_READING) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Total utilities amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
			);
		}

		String otherDescription = trimToNull(rawOtherDescription);
		if (other.signum() > 0 && otherDescription == null) {
			throw BusinessRuleException.unprocessable(
					"OTHER_CHARGES_DESCRIPTION_REQUIRED",
					"Please provide a description when adding other charges."
			);
		}
		if (other.signum() == 0) {
			otherDescription = null;
		}

		BigDecimal total = MoneyUtils.scale(rent.add(utilities).add(other));
		if (!MoneyUtils.isPositive(total)) {
			throw BusinessRuleException.unprocessable(
					"NON_POSITIVE_BILL_TOTAL",
					"Total bill amount must be greater than ₱0.00."
			);
		}
		if (total.compareTo(MAX_MONETARY_OR_READING) > 0) {
			throw BusinessRuleException.unprocessable(
					"AMOUNT_TOO_LARGE",
					"Total bill amount cannot exceed " + MoneyUtils.formatPeso(MAX_MONETARY_OR_READING) + "."
			);
		}

		return new ValidatedCharges(rent, utilities, electricity, water, other, otherDescription, total);
	}

	private Map<String, Object> snapshotBillForAudit(Bill bill) {
		return AuditMapBuilder.of()
				.put("rentAmount", bill.getRentAmount())
				.put("utilitiesAmount", bill.getUtilitiesAmount())
				.put("electricityAmount", bill.getElectricityAmount())
				.put("waterAmount", bill.getWaterAmount())
				.put("otherChargesAmount", bill.getOtherChargesAmount())
				.put("otherChargesDescription", bill.getOtherChargesDescription())
				.put("totalAmount", bill.getTotalAmount())
				.put("paidAmount", bill.getPaidAmount())
				.put("balanceAmount", bill.getBalanceAmount())
				.put("dueDate", bill.getDueDate() != null ? bill.getDueDate().toString() : null)
				.put("notes", bill.getNotes())
				.put("status", bill.getStatus().name())
				.build();
	}

	private static String capitalize(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	private String trimToNull(String value) {
		return NameNormalizer.trimToNull(value);
	}

	private record ResolvedUtility(
			boolean present,
			BigDecimal amount,
			BigDecimal prevReading,
			BigDecimal currReading,
			BigDecimal rate
	) {
	}

	private record ValidatedCharges(
			BigDecimal rent,
			BigDecimal utilities,
			ResolvedUtility electricity,
			ResolvedUtility water,
			BigDecimal other,
			String otherDescription,
			BigDecimal total
	) {
	}
}
