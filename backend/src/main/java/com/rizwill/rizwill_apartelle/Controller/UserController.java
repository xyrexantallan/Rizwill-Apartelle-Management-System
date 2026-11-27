package com.rizwill.rizwill_apartelle.Controller;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Dto.CreateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.SetTempPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateUserRequest;
import com.rizwill.rizwill_apartelle.Dto.UserDto;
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
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Service.UserService;

@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('LANDLORD')")
public class UserController {

	private final UserService userService;

	public UserController(UserService userService) {
		this.userService = userService;
	}

	@GetMapping
	public PageResponse<UserDto> listUsers(
			@RequestParam(required = false) String search,
			@RequestParam(required = false) Role role,
			@RequestParam(required = false) Boolean active,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size
	) {
		int safePage = Math.max(0, page);
		int safeSize = Math.min(Math.max(1, size), 100);
		Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
		return userService.listUsers(search, role, active, pageable);
	}

	@GetMapping("/{id}")
	public UserDto getUser(@PathVariable Long id) {
		return userService.getUser(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public UserDto createCaretaker(@Valid @RequestBody CreateUserRequest request) {
		return userService.createCaretaker(request, SecurityUtils.currentUser());
	}

	@PutMapping("/{id}")
	public UserDto updateUser(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request) {
		return userService.updateUser(id, request, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/disable")
	public UserDto disableUser(@PathVariable Long id) {
		return userService.disableUser(id, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/enable")
	public UserDto enableUser(@PathVariable Long id) {
		return userService.enableUser(id, SecurityUtils.currentUser());
	}

	@PostMapping("/{id}/temp-password")
	public UserDto setTemporaryPassword(
			@PathVariable Long id,
			@Valid @RequestBody SetTempPasswordRequest request
	) {
		return userService.setTemporaryPassword(id, request, SecurityUtils.currentUser());
	}
}
