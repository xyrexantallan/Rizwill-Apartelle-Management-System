package com.rizwill.rizwill_apartelle.Controller;

import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Dto.ChangePasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.UpdateAccountRequest;
import com.rizwill.rizwill_apartelle.Dto.UserDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Service.UserService;

@RestController
@RequestMapping("/api/account")
public class AccountController {

	private final UserService userService;

	public AccountController(UserService userService) {
		this.userService = userService;
	}

	@GetMapping
	public UserDto getMyAccount() {
		return userService.getMyAccount(SecurityUtils.currentUser());
	}

	@PutMapping
	public LoginResponse updateMyAccount(@Valid @RequestBody UpdateAccountRequest request) {
		return userService.updateMyAccount(SecurityUtils.currentUser(), request);
	}

	@PostMapping("/change-password")
	public LoginResponse changeMyPassword(@Valid @RequestBody ChangePasswordRequest request) {
		return userService.changeMyPassword(SecurityUtils.currentUser(), request);
	}
}
