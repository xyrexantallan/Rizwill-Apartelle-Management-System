package com.rizwill.rizwill_apartelle.Controller;

import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.CollectionSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.CreatePaymentRequest;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.PaymentReceiptDto;
import com.rizwill.rizwill_apartelle.Dto.ReferenceCheckResponse;
import com.rizwill.rizwill_apartelle.Dto.UpdatePaymentRequest;
import com.rizwill.rizwill_apartelle.Enum.PaymentMethod;
import com.rizwill.rizwill_apartelle.Service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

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
				Sort.by(Sort.Order.desc("paymentDate"), Sort.Order.desc("id"))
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
	public PaymentDto createPayment(@Valid @RequestBody CreatePaymentRequest request) {
		return paymentService.createPayment(request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	public PaymentDto updatePayment(@PathVariable Long id, @Valid @RequestBody UpdatePaymentRequest request) {
		return paymentService.updatePayment(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deletePayment(@PathVariable Long id) {
		paymentService.deletePayment(id);
	}
}
