package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.CsvUtils;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ReferenceNumberValidator;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Dto.CollectionSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.CreatePaymentRequest;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.PaymentReceiptDto;
import com.rizwill.rizwill_apartelle.Dto.RecorderCollectionSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.ReferenceCheckResponse;
import com.rizwill.rizwill_apartelle.Dto.UpdatePaymentRequest;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.PaymentIdempotencyKey;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Entity.ReceiptSequence;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentIdempotencyKeyRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
import com.rizwill.rizwill_apartelle.Repository.ReceiptSequenceRepository;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

	private static final Object RECEIPT_SEQ_INIT_LOCK = new Object();

	private final PaymentRepository paymentRepository;
	private final BillRepository billRepository;
	private final ReceiptSequenceRepository receiptSequenceRepository;
	private final PaymentIdempotencyKeyRepository idempotencyKeyRepository;
	private final AuditService auditService;
	private final Clock clock;

	public PaymentService(
			PaymentRepository paymentRepository,
			BillRepository billRepository,
			ReceiptSequenceRepository receiptSequenceRepository,
			PaymentIdempotencyKeyRepository idempotencyKeyRepository,
			AuditService auditService,
			Clock clock
	) {
		this.paymentRepository = paymentRepository;
		this.billRepository = billRepository;
		this.receiptSequenceRepository = receiptSequenceRepository;
		this.idempotencyKeyRepository = idempotencyKeyRepository;
		this.auditService = auditService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<PaymentDto> listPayments(
			Long tenantId,
			String referenceNumber,
			PaymentMethod method,
			Long billId,
			String search,
			Pageable pageable
	) {
		return listPayments(tenantId, referenceNumber, method, billId, null, null, search, pageable);
	}

	@Transactional(readOnly = true)
	public PageResponse<PaymentDto> listPayments(
			Long tenantId,
			String referenceNumber,
			PaymentMethod method,
			Long billId,
			LocalDate dateFrom,
			LocalDate dateTo,
			String search,
			Pageable pageable
	) {
		Specification<Payment> spec = buildPaymentSpec(tenantId, referenceNumber, method, billId, dateFrom, dateTo, search);
		Page<Payment> page = paymentRepository.findAll(spec, pageable);
		return PageResponse.from(page, PaymentDto::from);
	}

	@Transactional(readOnly = true)
	public CollectionSummaryDto getCollectionSummary(LocalDate dateFrom, LocalDate dateTo, Long recordedById) {
		if (dateFrom != null && dateTo != null && dateTo.isBefore(dateFrom)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_DATE_RANGE",
					"End date cannot be earlier than start date."
			);
		}

		List<Payment> payments = paymentRepository.findForCollectionSummary(dateFrom, dateTo, recordedById);

		BigDecimal cashTotal = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal gcashTotal = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal bankTransferTotal = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal activeTotal = MoneyUtils.scale(BigDecimal.ZERO);
		long activeCount = 0L;
		BigDecimal voidedTotal = MoneyUtils.scale(BigDecimal.ZERO);
		long voidedCount = 0L;

		Map<Long, RecorderAccumulator> byRecorderMap = new LinkedHashMap<>();

		for (Payment p : payments) {
			BigDecimal amt = MoneyUtils.scale(p.getAmount());
			boolean onVoided = p.getBill() != null && p.getBill().getStatus() == BillStatus.VOIDED;
			if (onVoided) {
				voidedTotal = MoneyUtils.scale(voidedTotal.add(amt));
				voidedCount++;
				continue;
			}

			activeTotal = MoneyUtils.scale(activeTotal.add(amt));
			activeCount++;
			if (p.getMethod() == PaymentMethod.CASH) {
				cashTotal = MoneyUtils.scale(cashTotal.add(amt));
			} else if (p.getMethod() == PaymentMethod.GCASH) {
				gcashTotal = MoneyUtils.scale(gcashTotal.add(amt));
			} else if (p.getMethod() == PaymentMethod.BANK_TRANSFER) {
				bankTransferTotal = MoneyUtils.scale(bankTransferTotal.add(amt));
			}

			User recorder = p.getRecordedBy();
			if (recorder != null) {
				RecorderAccumulator acc = byRecorderMap.computeIfAbsent(
						recorder.getId(),
						k -> new RecorderAccumulator(recorder.getId(), recorder.getFullName(), recorder.getRole())
				);
				acc.add(p.getMethod(), amt);
			}
		}

		List<RecorderCollectionSummaryDto> byRecorder = byRecorderMap.values().stream()
				.map(RecorderAccumulator::toDto)
				.sorted(Comparator.comparing(RecorderCollectionSummaryDto::activeTotal, Comparator.reverseOrder())
						.thenComparing(RecorderCollectionSummaryDto::fullName, String.CASE_INSENSITIVE_ORDER))
				.toList();

		return new CollectionSummaryDto(
				dateFrom,
				dateTo,
				recordedById,
				cashTotal,
				gcashTotal,
				bankTransferTotal,
				activeTotal,
				activeCount,
				voidedTotal,
				voidedCount,
				byRecorder
		);
	}

	@Transactional(readOnly = true)
	public byte[] exportPaymentsCsv(
			Long tenantId,
			PaymentMethod method,
			String referenceNumber,
			LocalDate dateFrom,
			LocalDate dateTo,
			String search
	) {
		Specification<Payment> spec = buildPaymentSpec(tenantId, referenceNumber, method, null, dateFrom, dateTo, search);
		Sort sort = Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
		List<Payment> payments = paymentRepository.findAll(spec, sort);

		List<String> rows = new ArrayList<>(payments.size() + 1);
		rows.add(CsvUtils.row(
				"Receipt Number", "Payment Date", "Tenant", "Room", "Billing Month",
				"Amount", "Method", "Reference Number", "Bill Status", "On Voided Bill",
				"Recorded By", "Notes"
		));
		for (Payment p : payments) {
			PaymentDto dto = PaymentDto.from(p);
			rows.add(CsvUtils.row(
					dto.receiptNumber(),
					dto.paymentDate(),
					dto.tenantName(),
					dto.roomNumber(),
					dto.billingMonth(),
					dto.amount(),
					dto.method(),
					dto.referenceNumber(),
					dto.billStatus(),
					dto.onVoidedBill() ? "YES" : "NO",
					dto.recordedByName(),
					dto.notes()
			));
		}
		return CsvUtils.buildCsvBytes(rows);
	}

	@Transactional(readOnly = true)
	public ReferenceCheckResponse checkReference(PaymentMethod method, String referenceNumber, Long excludePaymentId) {
		if (method == null) {
			throw BusinessRuleException.badRequest("METHOD_REQUIRED", "Payment method is required.");
		}
		if (method == PaymentMethod.CASH) {
			return new ReferenceCheckResponse(
					true, false, "NOT_REQUIRED",
					"Reference number is not needed for cash payments.",
					null, null, null, null, null, null
			);
		}
		ReferenceNumberValidator.ValidationResult res = ReferenceNumberValidator.validate(method, referenceNumber);
		if (!res.valid()) {
			return new ReferenceCheckResponse(
					false, false, res.code(), res.message(),
					res.normalizedReference(), null, null, null, null, null
			);
		}
		Optional<Payment> existing = excludePaymentId == null
				? paymentRepository.findFirstByNormalizedReferenceWithDetails(res.normalizedReference())
				: paymentRepository.findFirstByNormalizedReferenceAndIdNotWithDetails(res.normalizedReference(), excludePaymentId);
		if (existing.isPresent()) {
			Payment match = existing.get();
			String conflictMsg = "Already used on receipt " + match.getReceiptNumber()
					+ " (" + match.getTenant().getFullName() + ", " + match.getPaymentDate() + ").";
			return new ReferenceCheckResponse(
					false, true, "DUPLICATE_REFERENCE_NUMBER", conflictMsg,
					res.normalizedReference(), match.getId(), match.getReceiptNumber(),
					match.getTenant().getFullName(), match.getPaymentDate(), match.getMethod()
			);
		}
		return new ReferenceCheckResponse(
				true, false, "VALID", "Format valid and unused.",
				res.normalizedReference(), null, null, null, null, null
		);
	}

	@Transactional(readOnly = true)
	public PaymentDto getPayment(Long id) {
		Payment payment = paymentRepository.findByIdWithDetails(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment", id));
		return PaymentDto.from(payment);
	}

	@Transactional(readOnly = true)
	public PaymentReceiptDto getReceipt(Long id) {
		Payment payment = paymentRepository.findByIdWithDetails(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment", id));
		return PaymentReceiptDto.from(payment);
	}

	@Transactional
	public PaymentDto createPayment(CreatePaymentRequest request) {
		return createPayment(request, null);
	}

	@Transactional
	public PaymentDto createPayment(CreatePaymentRequest request, String rawIdempotencyKey) {
		String idempotencyKey = trimToNull(rawIdempotencyKey);
		if (idempotencyKey != null) {
			if (idempotencyKey.length() > 128) {
				throw BusinessRuleException.unprocessable(
						"INVALID_IDEMPOTENCY_KEY",
						"Idempotency-Key must not exceed 128 characters."
				);
			}
			Optional<PaymentIdempotencyKey> existingKey = idempotencyKeyRepository.findById(idempotencyKey);
			if (existingKey.isPresent()) {
				Payment existingPayment = paymentRepository.findByIdWithDetails(existingKey.get().getPaymentId())
						.orElseThrow(() -> new ResourceNotFoundException("Payment", existingKey.get().getPaymentId()));
				return PaymentDto.from(existingPayment);
			}
		}

		BigDecimal amount = MoneyUtils.scale(request.amount());
		if (!MoneyUtils.isPositive(amount)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_PAYMENT_AMOUNT",
					"Payment amount must be greater than ₱0.00."
			);
		}

		validatePaymentDate(request.paymentDate());

		NormalizedReference ref = validateAndNormalizeReference(request.method(), request.referenceNumber(), null);

		// Acquire PESSIMISTIC_WRITE lock on the bill so concurrent payments cannot overpay
		Bill bill = billRepository.findByIdForUpdate(request.billId())
				.orElseThrow(() -> new ResourceNotFoundException("Bill", request.billId()));

		if (bill.getStatus() == BillStatus.VOIDED) {
			throw BusinessRuleException.unprocessable(
					"BILL_VOIDED",
					"Cannot record a payment on a voided bill."
			);
		}
		if (bill.getStatus() == BillStatus.PAID) {
			throw BusinessRuleException.unprocessable(
					"BILL_ALREADY_PAID",
					"This bill is already fully paid."
			);
		}

		BigDecimal currentPaid = MoneyUtils.scale(paymentRepository.sumAmountByBillId(bill.getId()));
		BigDecimal remainingBalance = MoneyUtils.scale(bill.getTotalAmount().subtract(currentPaid));
		if (amount.compareTo(remainingBalance) > 0) {
			throw BusinessRuleException.unprocessable(
					"PAYMENT_EXCEEDS_BALANCE",
					"Payment amount (" + MoneyUtils.formatPeso(amount)
							+ ") exceeds the remaining balance (" + MoneyUtils.formatPeso(remainingBalance) + ")."
			);
		}

		User actor = SecurityUtils.currentUser();

		Payment payment = new Payment();
		payment.setReceiptNumber(generateNextReceiptNumber(request.paymentDate()));
		payment.setBill(bill);
		payment.setTenant(bill.getTenant());
		payment.setAmount(amount);
		payment.setMethod(request.method());
		payment.setReferenceNumber(ref.displayReference());
		payment.setNormalizedReferenceNumber(ref.normalizedReference());
		payment.setPaymentDate(request.paymentDate());
		payment.setNotes(trimToNull(request.notes()));
		payment.setRecordedBy(actor);

		Payment savedPayment = paymentRepository.saveAndFlush(payment);

		BigDecimal newPaid = MoneyUtils.scale(currentPaid.add(amount));
		BigDecimal newBalance = MoneyUtils.scale(bill.getTotalAmount().subtract(newPaid));
		bill.setPaidAmount(newPaid);
		bill.setBalanceAmount(newBalance);
		bill.setStatus(BillService.resolveStatus(newPaid, newBalance));
		billRepository.save(bill);

		if (idempotencyKey != null) {
			idempotencyKeyRepository.save(new PaymentIdempotencyKey(
					idempotencyKey,
					savedPayment.getId(),
					LocalDateTime.now(clock)
			));
		}

		return PaymentDto.from(savedPayment);
	}

	@Transactional
	public PaymentDto updatePayment(Long id, UpdatePaymentRequest request) {
		String reason = trimToNull(request.reason());
		if (reason == null) {
			throw BusinessRuleException.unprocessable(
					"EDIT_REASON_REQUIRED",
					"A reason is required to edit a payment."
			);
		}

		BigDecimal newAmount = MoneyUtils.scale(request.amount());
		if (!MoneyUtils.isPositive(newAmount)) {
			throw BusinessRuleException.unprocessable(
					"INVALID_PAYMENT_AMOUNT",
					"Payment amount must be greater than ₱0.00."
			);
		}

		validatePaymentDate(request.paymentDate());

		Payment payment = paymentRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment", id));

		Bill bill = billRepository.findByIdForUpdate(payment.getBill().getId())
				.orElseThrow(() -> new ResourceNotFoundException("Bill", payment.getBill().getId()));
		if (bill.getStatus() == BillStatus.VOIDED) {
			throw BusinessRuleException.unprocessable(
					"BILL_VOIDED",
					"Cannot edit a payment on a voided bill."
			);
		}

		NormalizedReference ref = validateAndNormalizeReference(request.method(), request.referenceNumber(), payment.getId());

		BigDecimal otherPaymentsSum = MoneyUtils.scale(
				paymentRepository.sumAmountByBillIdAndIdNot(bill.getId(), payment.getId())
		);
		BigDecimal maxAllowed = MoneyUtils.scale(bill.getTotalAmount().subtract(otherPaymentsSum));
		if (newAmount.compareTo(maxAllowed) > 0) {
			throw BusinessRuleException.unprocessable(
					"PAYMENT_EXCEEDS_BALANCE",
					"Updated payment amount (" + MoneyUtils.formatPeso(newAmount)
							+ ") exceeds the remaining allowed amount (" + MoneyUtils.formatPeso(maxAllowed) + ")."
			);
		}

		Map<String, Object> oldValues = snapshotPaymentForAudit(payment, bill);

		payment.setAmount(newAmount);
		payment.setMethod(request.method());
		payment.setReferenceNumber(ref.displayReference());
		payment.setNormalizedReferenceNumber(ref.normalizedReference());
		payment.setPaymentDate(request.paymentDate());
		payment.setNotes(trimToNull(request.notes()));
		Payment savedPayment = paymentRepository.saveAndFlush(payment);

		BigDecimal newPaid = MoneyUtils.scale(otherPaymentsSum.add(newAmount));
		BigDecimal newBalance = MoneyUtils.scale(bill.getTotalAmount().subtract(newPaid));
		bill.setPaidAmount(newPaid);
		bill.setBalanceAmount(newBalance);
		if (bill.getStatus() != BillStatus.VOIDED) {
			bill.setStatus(BillService.resolveStatus(newPaid, newBalance));
		}
		billRepository.save(bill);

		Map<String, Object> newValues = snapshotPaymentForAudit(savedPayment, bill);
		newValues.put("reason", reason);

		auditService.record(
				AuditAction.PAYMENT_EDIT,
				AuditEntityType.PAYMENT,
				savedPayment.getId(),
				"Edited payment " + savedPayment.getReceiptNumber() + " for " + bill.getTenant().getFullName()
						+ ". Reason: " + reason,
				oldValues,
				newValues
		);

		return PaymentDto.from(savedPayment);
	}

	@Transactional
	public void deletePayment(Long id, String rawReason) {
		String reason = trimToNull(rawReason);
		if (reason == null) {
			throw BusinessRuleException.unprocessable(
					"DELETE_REASON_REQUIRED",
					"A reason is required to delete a payment."
			);
		}

		Payment payment = paymentRepository.findById(id)
				.orElseThrow(() -> new ResourceNotFoundException("Payment", id));

		Bill bill = billRepository.findByIdForUpdate(payment.getBill().getId())
				.orElseThrow(() -> new ResourceNotFoundException("Bill", payment.getBill().getId()));

		Map<String, Object> oldValues = snapshotPaymentForAudit(payment, bill);
		Long paymentId = payment.getId();
		String receiptNumber = payment.getReceiptNumber();
		String tenantName = bill.getTenant().getFullName();

		paymentRepository.delete(payment);
		paymentRepository.flush();

		BigDecimal newPaid = MoneyUtils.scale(paymentRepository.sumAmountByBillId(bill.getId()));
		BigDecimal newBalance = MoneyUtils.scale(bill.getTotalAmount().subtract(newPaid));
		bill.setPaidAmount(newPaid);
		bill.setBalanceAmount(newBalance);
		if (bill.getStatus() != BillStatus.VOIDED) {
			bill.setStatus(BillService.resolveStatus(newPaid, newBalance));
		}
		billRepository.save(bill);

		Map<String, Object> newValues = new LinkedHashMap<>();
		newValues.put("reason", reason);
		newValues.put("billId", bill.getId());
		newValues.put("billPaidAmount", bill.getPaidAmount());
		newValues.put("billBalanceAmount", bill.getBalanceAmount());
		newValues.put("billStatus", bill.getStatus().name());

		auditService.record(
				AuditAction.PAYMENT_DELETE,
				AuditEntityType.PAYMENT,
				paymentId,
				"Deleted payment " + receiptNumber + " for " + tenantName + ". Reason: " + reason,
				oldValues,
				newValues
		);
	}

	public static String normalizeReference(String raw) {
		return ReferenceNumberValidator.normalize(raw);
	}

	private Specification<Payment> buildPaymentSpec(
			Long tenantId,
			String referenceNumber,
			PaymentMethod method,
			Long billId,
			LocalDate dateFrom,
			LocalDate dateTo,
			String search
	) {
		return (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			Join<Payment, Bill> billJoin = root.join("bill", JoinType.LEFT);
			Join<Bill, Room> roomJoin = billJoin.join("room", JoinType.LEFT);
			Join<Payment, Tenant> tenantJoin = root.join("tenant", JoinType.LEFT);

			if (tenantId != null) {
				predicates.add(cb.equal(tenantJoin.get("id"), tenantId));
			}
			if (billId != null) {
				predicates.add(cb.equal(billJoin.get("id"), billId));
			}
			if (method != null) {
				predicates.add(cb.equal(root.get("method"), method));
			}
			if (dateFrom != null) {
				predicates.add(cb.greaterThanOrEqualTo(root.get("paymentDate"), dateFrom));
			}
			if (dateTo != null) {
				predicates.add(cb.lessThanOrEqualTo(root.get("paymentDate"), dateTo));
			}
			if (referenceNumber != null && !referenceNumber.isBlank()) {
				String normRef = normalizeReference(referenceNumber);
				String rawPattern = "%" + referenceNumber.trim().toLowerCase(Locale.ROOT) + "%";
				Predicate rawMatch = cb.like(cb.lower(root.get("referenceNumber")), rawPattern);
				if (normRef != null) {
					predicates.add(cb.or(
							cb.like(root.get("normalizedReferenceNumber"), "%" + normRef + "%"),
							rawMatch
					));
				} else {
					predicates.add(rawMatch);
				}
			}
			if (search != null && !search.isBlank()) {
				String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
				String normSearch = normalizeReference(search);
				List<Predicate> searchPredicates = new ArrayList<>();
				searchPredicates.add(cb.like(cb.lower(root.get("receiptNumber")), pattern));
				searchPredicates.add(cb.like(cb.lower(root.get("referenceNumber")), pattern));
				if (normSearch != null) {
					searchPredicates.add(cb.like(root.get("normalizedReferenceNumber"), "%" + normSearch + "%"));
				}
				searchPredicates.add(cb.like(cb.lower(tenantJoin.get("fullName")), pattern));
				searchPredicates.add(cb.like(cb.lower(roomJoin.get("roomNumber")), pattern));
				searchPredicates.add(cb.like(cb.lower(billJoin.get("billingMonth")), pattern));
				searchPredicates.add(cb.like(cb.lower(root.get("notes")), pattern));
				predicates.add(cb.or(searchPredicates.toArray(new Predicate[0])));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};
	}

	private void validatePaymentDate(LocalDate paymentDate) {
		LocalDate todayPh = LocalDate.now(clock);
		if (paymentDate.isAfter(todayPh)) {
			throw BusinessRuleException.unprocessable(
					"FUTURE_PAYMENT_DATE",
					"Payment date cannot be in the future."
			);
		}
	}

	private NormalizedReference validateAndNormalizeReference(
			PaymentMethod method,
			String rawReference,
			Long excludePaymentId
	) {
		if (method == PaymentMethod.CASH) {
			return new NormalizedReference(null, null);
		}

		ReferenceNumberValidator.ValidationResult res = ReferenceNumberValidator.validate(method, rawReference);
		if (!res.valid()) {
			throw BusinessRuleException.unprocessable(res.code(), res.message());
		}

		Optional<Payment> existing = excludePaymentId == null
				? paymentRepository.findFirstByNormalizedReferenceWithDetails(res.normalizedReference())
				: paymentRepository.findFirstByNormalizedReferenceAndIdNotWithDetails(res.normalizedReference(), excludePaymentId);

		if (existing.isPresent()) {
			Payment match = existing.get();
			throw BusinessRuleException.conflict(
					"DUPLICATE_REFERENCE_NUMBER",
					"Reference number '" + res.displayReference() + "' was already used on receipt "
							+ match.getReceiptNumber() + " (" + match.getTenant().getFullName() + ")."
			);
		}

		return new NormalizedReference(res.displayReference(), res.normalizedReference());
	}

	private String generateNextReceiptNumber(LocalDate paymentDate) {
		String ym = String.format("%04d%02d", paymentDate.getYear(), paymentDate.getMonthValue());
		String prefix = "OR-" + ym + "-";

		ReceiptSequence sequence = receiptSequenceRepository.findByYearMonthKeyForUpdate(ym).orElse(null);
		if (sequence == null) {
			synchronized (RECEIPT_SEQ_INIT_LOCK) {
				sequence = receiptSequenceRepository.findByYearMonthKeyForUpdate(ym).orElse(null);
				if (sequence == null) {
					int existingMax = findMaxReceiptSequenceNumeric(prefix);
					sequence = receiptSequenceRepository.saveAndFlush(new ReceiptSequence(ym, existingMax));
				}
			}
		}

		int existingMax = findMaxReceiptSequenceNumeric(prefix);
		int next = Math.max(sequence.getLastSequence(), existingMax) + 1;
		sequence.setLastSequence(next);
		receiptSequenceRepository.saveAndFlush(sequence);
		return String.format("%s%04d", prefix, next);
	}

	private int findMaxReceiptSequenceNumeric(String prefix) {
		int max = 0;
		for (String receiptNumber : paymentRepository.findReceiptNumbersByPrefix(prefix)) {
			if (receiptNumber != null && receiptNumber.startsWith(prefix)) {
				String suffix = receiptNumber.substring(prefix.length());
				try {
					int parsed = Integer.parseInt(suffix);
					if (parsed > max) {
						max = parsed;
					}
				} catch (NumberFormatException ignored) {
					// Ignore non-numeric legacy suffixes
				}
			}
		}
		return max;
	}

	private Map<String, Object> snapshotPaymentForAudit(Payment payment, Bill bill) {
		Map<String, Object> snapshot = new LinkedHashMap<>();
		snapshot.put("receiptNumber", payment.getReceiptNumber());
		snapshot.put("billId", bill.getId());
		snapshot.put("amount", payment.getAmount());
		snapshot.put("method", payment.getMethod().name());
		snapshot.put("referenceNumber", payment.getReferenceNumber());
		snapshot.put("paymentDate", payment.getPaymentDate() != null ? payment.getPaymentDate().toString() : null);
		snapshot.put("notes", payment.getNotes());
		snapshot.put("billPaidAmount", bill.getPaidAmount());
		snapshot.put("billBalanceAmount", bill.getBalanceAmount());
		snapshot.put("billStatus", bill.getStatus().name());
		return snapshot;
	}

	private String trimToNull(String value) {
		return NameNormalizer.trimToNull(value);
	}

	private record NormalizedReference(String displayReference, String normalizedReference) {
	}

	private static final class RecorderAccumulator {
		private final Long userId;
		private final String fullName;
		private final Role role;
		private BigDecimal cashTotal = MoneyUtils.scale(BigDecimal.ZERO);
		private BigDecimal gcashTotal = MoneyUtils.scale(BigDecimal.ZERO);
		private BigDecimal bankTransferTotal = MoneyUtils.scale(BigDecimal.ZERO);
		private BigDecimal activeTotal = MoneyUtils.scale(BigDecimal.ZERO);
		private long paymentCount = 0L;

		private RecorderAccumulator(Long userId, String fullName, Role role) {
			this.userId = userId;
			this.fullName = fullName;
			this.role = role;
		}

		private void add(PaymentMethod method, BigDecimal amount) {
			this.activeTotal = MoneyUtils.scale(this.activeTotal.add(amount));
			this.paymentCount++;
			if (method == PaymentMethod.CASH) {
				this.cashTotal = MoneyUtils.scale(this.cashTotal.add(amount));
			} else if (method == PaymentMethod.GCASH) {
				this.gcashTotal = MoneyUtils.scale(this.gcashTotal.add(amount));
			} else if (method == PaymentMethod.BANK_TRANSFER) {
				this.bankTransferTotal = MoneyUtils.scale(this.bankTransferTotal.add(amount));
			}
		}

		private RecorderCollectionSummaryDto toDto() {
			return new RecorderCollectionSummaryDto(
					userId, fullName, role, cashTotal, gcashTotal, bankTransferTotal, activeTotal, paymentCount
			);
		}
	}
}
