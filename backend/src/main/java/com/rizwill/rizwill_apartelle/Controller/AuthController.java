package com.rizwill.rizwill_apartelle.Controller;

import java.util.Map;

import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordResponse;
import com.rizwill.rizwill_apartelle.Dto.LoginRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.ResetPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.ValidateResetTokenResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;

	public AuthController(AuthService authService) {
		this.authService = authService;
	}

	@PostMapping("/login")
	public LoginResponse login(@Valid @RequestBody LoginRequest request) {
		return authService.login(request);
	}

	@PostMapping("/logout")
	public Map<String, String> logout() {
		authService.logout(SecurityUtils.currentUser());
		return Map.of("message", "Logged out successfully.");
	}

	@PostMapping("/forgot-password")
	public ForgotPasswordResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
		return authService.forgotPassword(request);
	}

	@GetMapping("/validate-reset-token")
	public ValidateResetTokenResponse validateResetToken(@RequestParam String token) {
		return authService.validateResetToken(token);
	}

	@PostMapping("/reset-password")
	public Map<String, String> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		authService.resetPassword(request);
		return Map.of("message", "Password has been reset successfully.");
	}
}
