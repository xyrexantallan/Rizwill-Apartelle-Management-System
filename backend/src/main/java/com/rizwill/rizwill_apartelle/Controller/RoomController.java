package com.rizwill.rizwill_apartelle.Controller;

import java.util.List;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Dto.CreateRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.RoomDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateRoomRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateRoomStatusRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Service.RoomService;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

	private final RoomService roomService;

	public RoomController(RoomService roomService) {
		this.roomService = roomService;
	}

	@GetMapping
	public PageResponse<RoomDto> listRooms(
			@RequestParam(required = false) RoomStatus status,
			@RequestParam(required = false) RoomType type,
			@RequestParam(required = false) String search,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.asc("roomNumber"), Sort.Order.asc("id")));
		return roomService.listRooms(status, type, search, pageable);
	}

	@GetMapping("/all")
	public List<RoomDto> listAllRooms() {
		return roomService.listAllRooms();
	}

	@GetMapping("/{id}")
	public RoomDto getRoom(@PathVariable Long id) {
		return roomService.getRoom(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('LANDLORD')")
	public RoomDto createRoom(@Valid @RequestBody CreateRoomRequest request) {
		return roomService.createRoom(request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('LANDLORD')")
	public RoomDto updateRoom(@PathVariable Long id, @Valid @RequestBody UpdateRoomRequest request) {
		return roomService.updateRoom(id, request);
	}

	@PatchMapping("/{id}/status")
	public RoomDto updateRoomStatus(
			@PathVariable Long id,
			@Valid @RequestBody UpdateRoomStatusRequest request
	) {
		return roomService.updateRoomStatus(id, request);
	}
}
