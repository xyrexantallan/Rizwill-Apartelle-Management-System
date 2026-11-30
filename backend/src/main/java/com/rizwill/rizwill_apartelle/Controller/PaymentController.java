package com.rizwill.rizwill_apartelle.Controller;

import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.CollectionSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.CreatePaymentRequest;
import com.rizwill.rizwill_apartelle.Dto.DeletePaymentRequest;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.PaymentReceiptDto;
import com.rizwill.rizwill_apartelle.Dto.ReferenceCheckResponse;
import com.rizwill.rizwill_apartelle.Dto.UpdatePaymentRequest;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Service.PaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

	private static final MediaType TEXT_CSV_UTF8 = MediaType.parseMediaType("text/csv; charset=UTF-8");

	private final PaymentService paymentService;

	public PaymentController(PaymentService paymentService) {
		this.paymentService = paymentService;
	}

	@GetMapping("/collection-summary")
	public CollectionSummaryDto getCollectionSummary(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
			@RequestParam(required = false) Long recordedById
	) {
		return paymentService.getCollectionSummary(dateFrom, dateTo, recordedById);
	}

	@GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
	public ResponseEntity<byte[]> exportPaymentsCsv(
			@RequestParam(required = false) Long tenantId,
			@RequestParam(required = false) PaymentMethod method,
			@RequestParam(required = false) String referenceNumber,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
			@RequestParam(required = false) String search
	) {
		byte[] csv = paymentService.exportPaymentsCsv(tenantId, method, referenceNumber, dateFrom, dateTo, search);
		return ResponseEntity.ok()
				.contentType(TEXT_CSV_UTF8)
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rizwill-payments.csv\"")
				.body(csv);
	}

	@GetMapping
	public PageResponse<PaymentDto> listPayments(
			@RequestParam(required = false) Long tenantId,
			@RequestParam(required = false) String referenceNumber,
			@RequestParam(required = false) PaymentMethod method,
			@RequestParam(required = false) Long billId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(
				safePage,
				safeSize,
				Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
		);
		return paymentService.listPayments(tenantId, referenceNumber, method, billId, dateFrom, dateTo, search, pageable);
	}

	@GetMapping("/check-reference")
	public ReferenceCheckResponse checkReference(
			@RequestParam PaymentMethod method,
			@RequestParam(required = false) String referenceNumber,
			@RequestParam(required = false) Long excludePaymentId
	) {
		return paymentService.checkReference(method, referenceNumber, excludePaymentId);
	}

	@GetMapping("/{id}")
	public PaymentDto getPayment(@PathVariable Long id) {
		return paymentService.getPayment(id);
	}

	@GetMapping("/{id}/receipt")
	public PaymentReceiptDto getReceipt(@PathVariable Long id) {
		return paymentService.getReceipt(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public PaymentDto createPayment(
			@Valid @RequestBody CreatePaymentRequest request,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
	) {
		return paymentService.createPayment(request, idempotencyKey);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	public PaymentDto updatePayment(@PathVariable Long id, @Valid @RequestBody UpdatePaymentRequest request) {
		return paymentService.updatePayment(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deletePayment(
			@PathVariable Long id,
			@RequestParam(required = false) @Size(max = 1000, message = "Reason must not exceed 1000 characters.") String reason,
			@Valid @RequestBody(required = false) DeletePaymentRequest body
	) {
		String effectiveReason = (body != null && body.reason() != null && !body.reason().isBlank())
				? body.reason()
				: reason;
		paymentService.deletePayment(id, effectiveReason);
	}
}
