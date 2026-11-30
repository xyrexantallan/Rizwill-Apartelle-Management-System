package com.rizwill.rizwill_apartelle.Controller;

import com.rizwill.rizwill_apartelle.Dto.BlocklistEntryDto;
import com.rizwill.rizwill_apartelle.Dto.CreateBlocklistRequest;
import com.rizwill.rizwill_apartelle.Dto.LiftBlocklistRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateBlocklistRequest;
import com.rizwill.rizwill_apartelle.Common.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Service.BlocklistService;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;

@RestController
@RequestMapping("/api/blocklist")
public class BlocklistController {

	private final BlocklistService blocklistService;

	public BlocklistController(BlocklistService blocklistService) {
		this.blocklistService = blocklistService;
	}

	@GetMapping
	public PageResponse<BlocklistEntryDto> listEntries(
			@RequestParam(required = false) String name,
			@RequestParam(required = false) String search,
			@RequestParam(required = false) BlocklistStatus status,
			@RequestParam(required = false) BlocklistReasonCategory category,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		String effectiveSearch = (name != null && !name.isBlank()) ? name : search;
		return blocklistService.listEntries(effectiveSearch, status, category, pageable);
	}

	@GetMapping("/{id}")
	public BlocklistEntryDto getEntry(@PathVariable Long id) {
		return blocklistService.getEntry(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public BlocklistEntryDto createEntry(@Valid @RequestBody CreateBlocklistRequest request) {
		return blocklistService.createEntry(request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	public BlocklistEntryDto updateEntry(
			@PathVariable Long id,
			@Valid @RequestBody UpdateBlocklistRequest request
	) {
		return blocklistService.updateEntry(id, request);
	}

	@PostMapping("/{id}/lift")
	@PreAuthorize("hasRole('LANDLORD')")
	public BlocklistEntryDto liftEntry(
			@PathVariable Long id,
			@Valid @RequestBody LiftBlocklistRequest request
	) {
		return blocklistService.liftEntry(id, request);
	}
}
