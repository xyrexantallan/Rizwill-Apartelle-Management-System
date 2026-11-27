package com.rizwill.rizwill_apartelle.Controller;

import java.time.LocalDate;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.CancelRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CompleteRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.DispatchRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RejectRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RepairDto;
import com.rizwill.rizwill_apartelle.Dto.RepairSummaryDto;
import com.rizwill.rizwill_apartelle.Dto.ResubmitRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateRepairRequest;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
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
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Service.RepairService;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;

@RestController
@RequestMapping("/api/repairs")
public class RepairController {

	private final RepairService repairService;

	public RepairController(RepairService repairService) {
		this.repairService = repairService;
	}

	@GetMapping
	public PageResponse<RepairDto> listRepairs(
			@RequestParam(required = false) RepairStatus status,
			@RequestParam(required = false) Long roomId,
			@RequestParam(required = false) RepairPriority priority,
			@RequestParam(required = false) RepairCategory category,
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
				Sort.by(
						Sort.Order.desc("reportedDate"),
						Sort.Order.desc("createdAt"),
						Sort.Order.desc("id")
				)
		);
		return repairService.listRepairs(status, roomId, priority, category, dateFrom, dateTo, search, pageable);
	}

	@GetMapping("/summary")
	public RepairSummaryDto getSummary(@RequestParam(required = false) String month) {
		return repairService.getSummary(month);
	}

	@GetMapping("/pending-approvals")
	public List<RepairDto> listPendingApprovals() {
		return repairService.listPendingApprovals();
	}

	@GetMapping("/{id}")
	public RepairDto getRepair(@PathVariable Long id) {
		return repairService.getRepair(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public RepairDto createRepair(@Valid @RequestBody CreateRepairRequest request) {
		return repairService.createRepair(request, SecurityUtils.currentUser());
	}

	@PutMapping("/{id}")
	public RepairDto updateRepair(
			@PathVariable Long id,
			@Valid @RequestBody UpdateRepairRequest request
	) {
		return repairService.updateRepair(id, request, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/resubmit")
	public RepairDto resubmitRepair(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) ResubmitRepairRequest request
	) {
		return repairService.resubmitRepair(id, request, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/approve")
	@PreAuthorize("hasRole('LANDLORD')")
	public RepairDto approveRepair(@PathVariable Long id) {
		return repairService.approveRepair(id, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/reject")
	@PreAuthorize("hasRole('LANDLORD')")
	public RepairDto rejectRepair(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) RejectRepairRequest request
	) {
		return repairService.rejectRepair(id, request, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/cancel")
	@PreAuthorize("hasRole('LANDLORD')")
	public RepairDto cancelRepair(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) CancelRepairRequest request
	) {
		return repairService.cancelRepair(id, request, SecurityUtils.currentUser());
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasRole('LANDLORD')")
	public void deleteRepair(@PathVariable Long id) {
		repairService.deleteRepair(id, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/dispatch")
	public RepairDto dispatchRepair(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) DispatchRepairRequest request
	) {
		return repairService.dispatchRepair(id, request, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/complete")
	public RepairDto completeRepair(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) CompleteRepairRequest request
	) {
		return repairService.completeRepair(id, request, SecurityUtils.currentUser());
	}
}
