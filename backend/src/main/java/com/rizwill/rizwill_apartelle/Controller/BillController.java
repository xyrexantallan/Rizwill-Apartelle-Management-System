package com.rizwill.rizwill_apartelle.Controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.BillDetailDto;
import com.rizwill.rizwill_apartelle.Dto.BillDto;
import com.rizwill.rizwill_apartelle.Dto.BulkBillPreviewDto;
import com.rizwill.rizwill_apartelle.Dto.BulkCreateBillsRequest;
import com.rizwill.rizwill_apartelle.Dto.BulkCreateBillsResponse;
import com.rizwill.rizwill_apartelle.Dto.CreateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.MonthlyIncomeSummary;
import com.rizwill.rizwill_apartelle.Dto.OverdueBillsResponse;
import com.rizwill.rizwill_apartelle.Dto.RentSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateBillRequest;
import com.rizwill.rizwill_apartelle.Dto.VoidBillRequest;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Service.BillService;
import com.rizwill.rizwill_apartelle.Service.BillingSummaryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/bills")
public class BillController {

	private static final MediaType TEXT_CSV_UTF8 = MediaType.parseMediaType("text/csv; charset=UTF-8");

	private final BillService billService;
	private final BillingSummaryService billingSummaryService;

	public BillController(BillService billService, BillingSummaryService billingSummaryService) {
		this.billService = billService;
		this.billingSummaryService = billingSummaryService;
	}

	@GetMapping("/suggest-rent")
	public RentSuggestionDto suggestRent(@RequestParam Long tenantId) {
		return billService.suggestRent(tenantId);
	}

	@GetMapping("/bulk-preview")
	public BulkBillPreviewDto getBulkBillPreview(
			@RequestParam String billingMonth,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueDate
	) {
		return billService.getBulkBillPreview(billingMonth, dueDate);
	}

	@PostMapping("/bulk")
	@ResponseStatus(HttpStatus.CREATED)
	public BulkCreateBillsResponse bulkCreateBills(@Valid @RequestBody BulkCreateBillsRequest request) {
		return billService.bulkCreateBills(request);
	}

	@GetMapping("/payable")
	public List<BillDto> listPayableBills(@RequestParam(required = false) String search) {
		return billService.listPayableBills(search);
	}

	@GetMapping("/overdue")
	public OverdueBillsResponse getOverdueBills() {
		return billService.getOverdueBills();
	}

	@GetMapping(value = "/overdue/export.csv", produces = "text/csv; charset=UTF-8")
	public ResponseEntity<byte[]> exportOverdueBillsCsv() {
		byte[] csv = billService.exportOverdueBillsCsv();
		return ResponseEntity.ok()
				.contentType(TEXT_CSV_UTF8)
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rizwill-overdue-bills.csv\"")
				.body(csv);
	}

	@GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
	public ResponseEntity<byte[]> exportBillsCsv(
			@RequestParam(required = false) Long tenantId,
			@RequestParam(required = false) BillStatus status,
			@RequestParam(required = false) String billingMonth,
			@RequestParam(required = false) String search
	) {
		byte[] csv = billService.exportBillsCsv(tenantId, status, billingMonth, search);
		return ResponseEntity.ok()
				.contentType(TEXT_CSV_UTF8)
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"rizwill-bills.csv\"")
				.body(csv);
	}

	@GetMapping("/monthly-summary")
	public MonthlyIncomeSummary getMonthlySummary(@RequestParam(required = false) String month) {
		YearMonth parsed = null;
		if (month != null && !month.isBlank()) {
			try {
				parsed = YearMonth.parse(month.trim());
			} catch (DateTimeParseException ex) {
				throw BusinessRuleException.badRequest("INVALID_MONTH", "Month must be in YYYY-MM format.");
			}
		}
		return billingSummaryService.getMonthlyIncomeSummary(parsed);
	}

	@GetMapping
	public PageResponse<BillDto> listBills(
			@RequestParam(required = false) Long tenantId,
			@RequestParam(required = false) BillStatus status,
			@RequestParam(required = false) String billingMonth,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(
				safePage,
				safeSize,
				Sort.by(Sort.Order.desc("billingMonth"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
		);
		return billService.listBills(tenantId, status, billingMonth, search, pageable);
	}

	@GetMapping("/{id}")
	public BillDetailDto getBill(@PathVariable Long id) {
		return billService.getBillDetail(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public BillDto createBill(@Valid @RequestBody CreateBillRequest request) {
		return billService.createBill(request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	public BillDto updateBill(@PathVariable Long id, @Valid @RequestBody UpdateBillRequest request) {
		return billService.updateBill(id, request);
	}

	@PostMapping("/{id}/void")
	@PreAuthorize("hasRole('LANDLORD')")
	public BillDto voidBill(@PathVariable Long id, @Valid @RequestBody(required = false) VoidBillRequest request) {
		return billService.voidBill(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteBill(@PathVariable Long id) {
		billService.deleteBill(id);
	}
}
