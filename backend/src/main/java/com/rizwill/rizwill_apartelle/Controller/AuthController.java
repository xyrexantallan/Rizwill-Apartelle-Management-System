package com.rizwill.rizwill_apartelle.Controller;

import java.util.Map;

import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordResponse;
import com.rizwill.rizwill_apartelle.Dto.LoginRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.ResetPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.ValidateResetTokenRequest;
import com.rizwill.rizwill_apartelle.Dto.ValidateResetTokenResponse;
import com.rizwill.rizwill_apartelle.Security.AuthRateLimiter;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

	private final AuthService authService;
	private final AuthRateLimiter authRateLimiter;

	public AuthController(AuthService authService, AuthRateLimiter authRateLimiter) {
		this.authService = authService;
		this.authRateLimiter = authRateLimiter;
	}

	@PostMapping("/login")
	public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
		authRateLimiter.checkLogin(httpRequest);
		return authService.login(request);
	}

	@PostMapping("/logout")
	public Map<String, String> logout() {
		authService.logout(SecurityUtils.currentUser());
		return Map.of("message", "Logged out successfully.");
	}

	@PostMapping("/forgot-password")
	public ForgotPasswordResponse forgotPassword(
			@Valid @RequestBody ForgotPasswordRequest request,
			HttpServletRequest httpRequest
	) {
		authRateLimiter.checkForgotPassword(httpRequest);
		return authService.forgotPassword(request);
	}

	@PostMapping("/validate-reset-token")
	public ValidateResetTokenResponse validateResetToken(
			@Valid @RequestBody ValidateResetTokenRequest request,
			HttpServletRequest httpRequest
	) {
		authRateLimiter.checkValidateResetToken(httpRequest);
		return authService.validateResetToken(request.token());
	}

	@PostMapping("/reset-password")
	public Map<String, String> resetPassword(
			@Valid @RequestBody ResetPasswordRequest request,
			HttpServletRequest httpRequest
	) {
		authRateLimiter.checkResetPassword(httpRequest);
		authService.resetPassword(request);
		return Map.of("message", "Password has been reset successfully.");
	}
}
