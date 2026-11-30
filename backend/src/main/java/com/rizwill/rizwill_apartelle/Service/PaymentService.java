package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Common.AuditMapBuilder;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.CsvUtils;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.ReferenceNumberValidator;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {

	private static final int MAX_CSV_EXPORT_ROWS = 10_000;

	private final PaymentRepository paymentRepository;
	private final BillRepository billRepository;
	private final ReceiptSequenceRepository receiptSequenceRepository;
	private final PaymentIdempotencyKeyRepository idempotencyKeyRepository;
	private final AuditService auditService;
	private final TransactionTemplate requiresNewTx;
	private final Clock clock;

	public PaymentService(
			PaymentRepository paymentRepository,
			BillRepository billRepository,
			ReceiptSequenceRepository receiptSequenceRepository,
			PaymentIdempotencyKeyRepository idempotencyKeyRepository,
			AuditService auditService,
			PlatformTransactionManager transactionManager,
			Clock clock
	) {
		this.paymentRepository = paymentRepository;
		this.billRepository = billRepository;
		this.receiptSequenceRepository = receiptSequenceRepository;
		this.idempotencyKeyRepository = idempotencyKeyRepository;
		this.auditService = auditService;
		this.requiresNewTx = new TransactionTemplate(transactionManager);
		this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
		SpecUtils.validateDateRange(dateFrom, dateTo, "End date cannot be earlier than start date.");
		Specification<Payment> spec = buildPaymentSpec(tenantId, referenceNumber, method, billId, dateFrom, dateTo, search);
		Page<Payment> page = paymentRepository.findAll(spec, pageable);
		return PageResponse.from(page, PaymentDto::from);
	}

	@Transactional(readOnly = true)
	public CollectionSummaryDto getCollectionSummary(LocalDate dateFrom, LocalDate dateTo, Long recordedById) {
		SpecUtils.validateDateRange(dateFrom, dateTo, "End date cannot be earlier than start date.");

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
		SpecUtils.validateDateRange(dateFrom, dateTo, "End date cannot be earlier than start date.");
		Specification<Payment> spec = buildPaymentSpec(tenantId, referenceNumber, method, null, dateFrom, dateTo, search);
		Sort sort = Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
		List<Payment> payments = paymentRepository.findAll(spec, PageRequest.of(0, MAX_CSV_EXPORT_ROWS + 1, sort)).getContent();
		if (payments.size() > MAX_CSV_EXPORT_ROWS) {
			throw BusinessRuleException.unprocessable(
					"EXPORT_LIMIT_EXCEEDED",
					"Payments CSV export cannot exceed " + MAX_CSV_EXPORT_ROWS + " rows. Narrow your filters and try again."
			);
		}

		return CsvUtils.writeCsv(
				new Object[] {
						"Receipt Number", "Payment Date", "Tenant", "Room", "Billing Month",
						"Amount", "Method", "Reference Number", "Bill Status", "On Voided Bill",
						"Recorded By", "Notes"
				},
				payments,
				p -> {
					PaymentDto dto = PaymentDto.from(p);
					return new Object[] {
							dto.receiptNumber(), dto.paymentDate(), dto.tenantName(), dto.roomNumber(),
							dto.billingMonth(), dto.amount(), dto.method(), dto.referenceNumber(),
							dto.billStatus(), dto.onVoidedBill() ? "YES" : "NO",
							dto.recordedByName(), dto.notes()
					};
				}
		);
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
		return PaymentDto.from(ResourceNotFoundException.requireFound(paymentRepository.findByIdWithDetails(id), "Payment", id));
	}

	@Transactional(readOnly = true)
	public PaymentReceiptDto getReceipt(Long id) {
		return PaymentReceiptDto.from(ResourceNotFoundException.requireFound(paymentRepository.findByIdWithDetails(id), "Payment", id));
	}

	@Transactional
	public PaymentDto createPayment(CreatePaymentRequest request) {
		return createPayment(request, null);
	}

	@Transactional
	public PaymentDto createPayment(CreatePaymentRequest request, String rawIdempotencyKey) {
		User actor = SecurityUtils.currentUser();
		String idempotencyKey = trimToNull(rawIdempotencyKey);
		String requestHash = null;
		if (idempotencyKey != null) {
			if (idempotencyKey.length() > 128) {
				throw BusinessRuleException.unprocessable(
						"INVALID_IDEMPOTENCY_KEY",
						"Idempotency-Key must not exceed 128 characters."
				);
			}
			requestHash = computeRequestHash(request);
			Optional<PaymentIdempotencyKey> existingKey = idempotencyKeyRepository.findById(idempotencyKey);
			if (existingKey.isPresent()) {
				return resolveIdempotentReplay(existingKey.get(), request.billId(), actor.getId(), requestHash);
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
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(request.billId()), "Bill", request.billId());

		// Re-check idempotency key after acquiring the bill lock to close concurrent replay races
		if (idempotencyKey != null) {
			Optional<PaymentIdempotencyKey> existingKey = idempotencyKeyRepository.findById(idempotencyKey);
			if (existingKey.isPresent()) {
				return resolveIdempotentReplay(existingKey.get(), bill.getId(), actor.getId(), requestHash);
			}
		}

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
			try {
				idempotencyKeyRepository.saveAndFlush(new PaymentIdempotencyKey(
						idempotencyKey,
						savedPayment.getId(),
						bill.getId(),
						actor.getId(),
						requestHash,
						LocalDateTime.now(clock)
				));
			} catch (DataIntegrityViolationException ex) {
				throw BusinessRuleException.conflict(
						"IDEMPOTENCY_KEY_CONFLICT",
						"This Idempotency-Key was already used for another payment request."
				);
			}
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

		// Lock Bill before loading/locking Payment so lock acquisition order matches createPayment
		Long billId = ResourceNotFoundException.requireFound(paymentRepository.findBillIdById(id), "Payment", id);
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(billId), "Bill", billId);
		Payment payment = ResourceNotFoundException.requireFound(paymentRepository.findByIdForUpdate(id), "Payment", id);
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
		if (reason.length() > 1000) {
			throw BusinessRuleException.badRequest(
					"VALIDATION_ERROR",
					"Reason must not exceed 1000 characters."
			);
		}

		// Lock Bill before loading/locking Payment so lock acquisition order matches createPayment/updatePayment
		Long billId = ResourceNotFoundException.requireFound(paymentRepository.findBillIdById(id), "Payment", id);
		Bill bill = ResourceNotFoundException.requireFound(billRepository.findByIdForUpdate(billId), "Bill", billId);
		Payment payment = ResourceNotFoundException.requireFound(paymentRepository.findByIdForUpdate(id), "Payment", id);

		if (bill.getStatus() == BillStatus.VOIDED) {
			throw BusinessRuleException.unprocessable(
					"BILL_VOIDED",
					"Cannot delete a payment on a voided bill."
			);
		}

		Map<String, Object> oldValues = snapshotPaymentForAudit(payment, bill);
		Long paymentId = payment.getId();
		String receiptNumber = payment.getReceiptNumber();
		String tenantName = bill.getTenant().getFullName();

		idempotencyKeyRepository.deleteByPaymentId(paymentId);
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

		Map<String, Object> newValues = AuditMapBuilder.of()
				.put("reason", reason)
				.put("billId", bill.getId())
				.put("billPaidAmount", bill.getPaidAmount())
				.put("billBalanceAmount", bill.getBalanceAmount())
				.put("billStatus", bill.getStatus().name())
				.build();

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

			SpecUtils.addEqualIfPresent(predicates, cb, tenantJoin.get("id"), tenantId);
			SpecUtils.addEqualIfPresent(predicates, cb, billJoin.get("id"), billId);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("method"), method);
			SpecUtils.addLocalDateRange(predicates, cb, root.get("paymentDate"), dateFrom, dateTo);
			if (referenceNumber != null && !referenceNumber.isBlank()) {
				String normRef = normalizeReference(referenceNumber);
				Predicate rawMatch = SpecUtils.likeLowerPattern(cb, root.get("referenceNumber"), SpecUtils.likePattern(referenceNumber));
				predicates.add(normRef != null
						? cb.or(SpecUtils.likePattern(cb, root.get("normalizedReferenceNumber"), "%" + SpecUtils.escapeLike(normRef) + "%"), rawMatch)
						: rawMatch);
			}
			if (search != null && !search.isBlank()) {
				String pattern = SpecUtils.likePattern(search);
				String normSearch = normalizeReference(search);
				List<Predicate> searchPredicates = new ArrayList<>();
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("receiptNumber"), pattern));
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("referenceNumber"), pattern));
				if (normSearch != null) {
					searchPredicates.add(SpecUtils.likePattern(cb, root.get("normalizedReferenceNumber"), "%" + SpecUtils.escapeLike(normSearch) + "%"));
				}
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, tenantJoin.get("fullName"), pattern));
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, roomJoin.get("roomNumber"), pattern));
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, billJoin.get("billingMonth"), pattern));
				searchPredicates.add(SpecUtils.likeLowerPattern(cb, root.get("notes"), pattern));
				predicates.add(cb.or(searchPredicates.toArray(new Predicate[0])));
			}
			return SpecUtils.toPredicate(cb, predicates);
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

	private PaymentDto resolveIdempotentReplay(
			PaymentIdempotencyKey existingKey,
			Long billId,
			Long actorId,
			String requestHash
	) {
		if (!existingKey.getBillId().equals(billId)
				|| !existingKey.getActorId().equals(actorId)
				|| !existingKey.getRequestHash().equals(requestHash)) {
			throw BusinessRuleException.conflict(
					"IDEMPOTENCY_KEY_CONFLICT",
					"This Idempotency-Key was already used for a different payment request."
			);
		}
		Payment existingPayment = ResourceNotFoundException.requireFound(
				paymentRepository.findByIdWithDetails(existingKey.getPaymentId()),
				"Payment",
				existingKey.getPaymentId()
		);
		return PaymentDto.from(existingPayment);
	}

	private String computeRequestHash(CreatePaymentRequest request) {
		String canonical = (request.billId() != null ? request.billId() : "")
				+ "|" + (request.amount() != null ? MoneyUtils.scale(request.amount()).toPlainString() : "")
				+ "|" + (request.method() != null ? request.method().name() : "")
				+ "|" + (trimToNull(request.referenceNumber()) != null ? trimToNull(request.referenceNumber()) : "")
				+ "|" + (request.paymentDate() != null ? request.paymentDate().toString() : "")
				+ "|" + (trimToNull(request.notes()) != null ? trimToNull(request.notes()) : "");
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
		}
	}

	private String generateNextReceiptNumber(LocalDate paymentDate) {
		String ym = String.format("%04d%02d", paymentDate.getYear(), paymentDate.getMonthValue());
		String prefix = "OR-" + ym + "-";

		// Seed missing row in an isolated REQUIRES_NEW transaction before taking a FOR UPDATE row lock
		// so concurrent first-of-month payments never deadlock on InnoDB gap locks.
		if (!receiptSequenceRepository.existsById(ym)) {
			try {
				requiresNewTx.executeWithoutResult(status -> {
					if (!receiptSequenceRepository.existsById(ym)) {
						int existingMax = findMaxReceiptSequenceNumeric(prefix);
						receiptSequenceRepository.saveAndFlush(new ReceiptSequence(ym, existingMax));
					}
				});
			} catch (DataIntegrityViolationException ignored) {
				// Another transaction committed the row first; lock and increment it below.
			}
		}

		ReceiptSequence sequence = receiptSequenceRepository.findByYearMonthKeyForUpdate(ym)
				.orElseThrow(() -> new IllegalStateException("Receipt sequence row missing for " + ym));

		int next = sequence.getLastSequence() + 1;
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
		return AuditMapBuilder.of()
				.put("receiptNumber", payment.getReceiptNumber())
				.put("billId", bill.getId())
				.put("amount", payment.getAmount())
				.put("method", payment.getMethod().name())
				.put("referenceNumber", payment.getReferenceNumber())
				.put("paymentDate", payment.getPaymentDate() != null ? payment.getPaymentDate().toString() : null)
				.put("notes", payment.getNotes())
				.put("billPaidAmount", bill.getPaidAmount())
				.put("billBalanceAmount", bill.getBalanceAmount())
				.put("billStatus", bill.getStatus().name())
				.build();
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
