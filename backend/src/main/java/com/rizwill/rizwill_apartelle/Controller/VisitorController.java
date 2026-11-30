package com.rizwill.rizwill_apartelle.Controller;

import java.time.LocalDate;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.TimeOutRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateVisitorLogRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInRequest;
import com.rizwill.rizwill_apartelle.Dto.VisitorCheckInResponse;
import com.rizwill.rizwill_apartelle.Dto.VisitorDetailDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorListDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSuggestionDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorSummaryDto;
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
import com.rizwill.rizwill_apartelle.Service.VisitorService;

@RestController
@RequestMapping("/api/visitors")
public class VisitorController {

	private final VisitorService visitorService;

	public VisitorController(VisitorService visitorService) {
		this.visitorService = visitorService;
	}

	@GetMapping("/suggest")
	public List<VisitorSuggestionDto> suggestVisitors(@RequestParam(name = "q", required = false) String q) {
		return visitorService.suggestVisitors(q);
	}

	@GetMapping("/summary")
	public VisitorSummaryDto getSummary() {
		return visitorService.getSummary();
	}

	@GetMapping
	public PageResponse<VisitorListDto> listVisitors(
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
			@RequestParam(required = false) Long tenantId,
			@RequestParam(required = false) String name,
			@RequestParam(required = false) String search,
			@RequestParam(required = false) Boolean currentlyInside,
			@RequestParam(required = false) Boolean denied,
			@RequestParam(required = false) Boolean deniedByName,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc("timeIn"), Sort.Order.desc("id")));
		String effectiveSearch = (name != null && !name.isBlank()) ? name : search;
		return visitorService.listVisitors(
				dateFrom,
				dateTo,
				tenantId,
				effectiveSearch,
				currentlyInside,
				denied,
				deniedByName,
				pageable
		);
	}

	@GetMapping("/{id}")
	public VisitorDetailDto getVisitor(@PathVariable Long id) {
		return visitorService.getVisitor(id);
	}

	@PostMapping("/check-in")
	public VisitorCheckInResponse checkIn(@Valid @RequestBody VisitorCheckInRequest request) {
		return visitorService.checkIn(request);
	}

	@PostMapping("/{id}/time-out")
	public VisitorDetailDto recordTimeOut(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) TimeOutRequest request
	) {
		return visitorService.recordTimeOut(id, request);
	}

	@PutMapping("/{id}")
	public VisitorDetailDto updateVisitor(
			@PathVariable Long id,
			@Valid @RequestBody UpdateVisitorLogRequest request
	) {
		return visitorService.updateVisitor(id, request);
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteVisitor(@PathVariable Long id) {
		visitorService.deleteVisitor(id);
	}
}
