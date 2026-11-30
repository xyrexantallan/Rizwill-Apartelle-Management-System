package com.rizwill.rizwill_apartelle.Controller;

import java.util.List;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.AssignRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateTenantRequest;
import com.rizwill.rizwill_apartelle.Dto.MoveOutPreviewResponse;
import com.rizwill.rizwill_apartelle.Dto.MoveOutRequest;
import com.rizwill.rizwill_apartelle.Dto.MoveOutResponse;
import com.rizwill.rizwill_apartelle.Dto.TenantDto;
import com.rizwill.rizwill_apartelle.Dto.TenantOptionDto;
import com.rizwill.rizwill_apartelle.Dto.TransferRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateTenantRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Service.TenantService;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

	private final TenantService tenantService;

	public TenantController(TenantService tenantService) {
		this.tenantService = tenantService;
	}

	@GetMapping
	public PageResponse<TenantDto> listTenants(
			@RequestParam(required = false) TenantStatus status,
			@RequestParam(required = false) Long roomId,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.asc("fullName"), Sort.Order.asc("id")));
		return tenantService.listTenants(status, roomId, search, pageable);
	}

	@GetMapping("/active")
	public List<TenantDto> listActiveTenants() {
		return tenantService.listActiveTenants();
	}

	@GetMapping("/options")
	public List<TenantOptionDto> listTenantOptions(@RequestParam(required = false) TenantStatus status) {
		return tenantService.listTenantOptions(status);
	}

	@GetMapping("/{id}")
	public TenantDto getTenant(@PathVariable Long id) {
		return tenantService.getTenant(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TenantDto createTenant(@Valid @RequestBody CreateTenantRequest request) {
		return tenantService.createTenant(request);
	}

	@PutMapping("/{id}")
	public TenantDto updateTenant(
			@PathVariable Long id,
			@Valid @RequestBody UpdateTenantRequest request
	) {
		return tenantService.updateTenant(id, request);
	}

	@PostMapping("/{id}/assign-room")
	public TenantDto assignRoom(
			@PathVariable Long id,
			@Valid @RequestBody AssignRoomRequest request
	) {
		return tenantService.assignRoom(id, request);
	}

	@PostMapping("/{id}/transfer-room")
	public TenantDto transferRoom(
			@PathVariable Long id,
			@Valid @RequestBody TransferRoomRequest request
	) {
		return tenantService.transferRoom(id, request);
	}

	@GetMapping("/{id}/move-out-preview")
	public MoveOutPreviewResponse getMoveOutPreview(@PathVariable Long id) {
		return tenantService.getMoveOutPreview(id);
	}

	@PostMapping("/{id}/move-out")
	public MoveOutResponse moveOut(
			@PathVariable Long id,
			@Valid @RequestBody(required = false) MoveOutRequest request
	) {
		return tenantService.moveOut(id, request);
	}
}
