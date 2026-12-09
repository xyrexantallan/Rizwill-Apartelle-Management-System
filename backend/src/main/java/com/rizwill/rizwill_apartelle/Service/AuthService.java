package com.rizwill.rizwill_apartelle.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.ForgotPasswordResponse;
import com.rizwill.rizwill_apartelle.Dto.LoginRequest;
import com.rizwill.rizwill_apartelle.Dto.LoginResponse;
import com.rizwill.rizwill_apartelle.Dto.ResetPasswordRequest;
import com.rizwill.rizwill_apartelle.Dto.UserDto;
import com.rizwill.rizwill_apartelle.Dto.ValidateResetTokenResponse;
import com.rizwill.rizwill_apartelle.Entity.PasswordResetToken;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.PasswordResetTokenRepository;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
import com.rizwill.rizwill_apartelle.Security.JwtService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	private static final Logger log = LoggerFactory.getLogger(AuthService.class);

	public static final long RESET_TOKEN_EXPIRY_MINUTES = 30;
	private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid email or password.";

	private final UserRepository userRepository;
	private final PasswordResetTokenRepository resetTokenRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final AppProperties appProperties;
	private final ObjectProvider<JavaMailSender> mailSenderProvider;
	private final String mailHost;
	private final String mailFrom;
	private final Clock clock;
	private final String dummyPasswordHash;
	private final SecureRandom secureRandom = new SecureRandom();

	public AuthService(
			UserRepository userRepository,
			PasswordResetTokenRepository resetTokenRepository,
			PasswordEncoder passwordEncoder,
			JwtService jwtService,
			AppProperties appProperties,
			ObjectProvider<JavaMailSender> mailSenderProvider,
			@Value("${spring.mail.host:}") String mailHost,
			@Value("${app.mail.from:${spring.mail.username:}}") String mailFrom,
			Clock clock
	) {
		this.userRepository = userRepository;
		this.resetTokenRepository = resetTokenRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.appProperties = appProperties;
		this.mailSenderProvider = mailSenderProvider;
		this.mailHost = mailHost != null ? mailHost.trim() : "";
		this.mailFrom = mailFrom != null ? mailFrom.trim() : "";
		this.clock = clock;
		this.dummyPasswordHash = passwordEncoder.encode("rizwill-dummy-timing-guard-2026!");
	}

	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		String email = normalizeEmail(request.email());
		boolean exceedsMaxBytes = PasswordValidator.exceedsMaxBytes(request.password());
		Optional<User> userOpt = userRepository.findByEmailIgnoreCase(email);
		if (userOpt.isEmpty()) {
			if (!exceedsMaxBytes) {
				passwordEncoder.matches(request.password(), dummyPasswordHash);
			}
			log.warn("Failed login attempt for unknown email.");
			throw BusinessRuleException.unauthorized("INVALID_CREDENTIALS", INVALID_CREDENTIALS_MESSAGE);
		}

		User user = userOpt.get();
		boolean matches = !exceedsMaxBytes && passwordEncoder.matches(request.password(), user.getPasswordHash());
		if (!matches) {
			throw BusinessRuleException.unauthorized("INVALID_CREDENTIALS", INVALID_CREDENTIALS_MESSAGE);
		}

		if (!user.isActive()) {
			throw BusinessRuleException.forbidden(
					"ACCOUNT_DISABLED",
					"Your account has been disabled. Contact the Landlord."
			);
		}

		JwtService.TokenResult issued = jwtService.issueToken(user);
		return new LoginResponse(issued.token(), issued.expiresAt(), UserDto.from(user));
	}

	@Transactional(readOnly = true)
	public void logout(User currentUser) {
		if (currentUser == null || !userRepository.existsById(currentUser.getId())) {
			throw BusinessRuleException.unauthorized("UNAUTHORIZED", "Account not found.");
		}
	}

	@Transactional
	public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
		String email = normalizeEmail(request.email());
		String genericMessage = "If an active account exists for that email, a password reset link has been sent.";

		Optional<User> userOpt = userRepository.findByEmailIgnoreCase(email);
		if (userOpt.isEmpty() || !userOpt.get().isActive()) {
			return new ForgotPasswordResponse(genericMessage);
		}

		User user = userOpt.get();
		Instant now = clock.instant();

		List<PasswordResetToken> previousTokens = resetTokenRepository.findByUserIdAndUsedAtIsNull(user.getId());
		for (PasswordResetToken prev : previousTokens) {
			prev.setUsedAt(now);
		}
		if (!previousTokens.isEmpty()) {
			resetTokenRepository.saveAll(previousTokens);
		}

		String rawToken = generateRawToken();
		String tokenHash = hashToken(rawToken);
		Instant expiresAt = now.plus(RESET_TOKEN_EXPIRY_MINUTES, ChronoUnit.MINUTES);
		resetTokenRepository.save(new PasswordResetToken(user, tokenHash, expiresAt, now));

		boolean smtpConfigured = !mailHost.isEmpty();
		if (smtpConfigured) {
			String baseUrl = resolveFrontendBaseUrl(appProperties.getFrontend().getUrl());
			String resetLink = baseUrl + "/reset-password?token=" + rawToken;
			sendResetEmailOrLog(user, resetLink);
		} else {
			log.info("Password reset requested for {}, but SMTP host is not configured; email delivery skipped.", user.getEmail());
		}

		return new ForgotPasswordResponse(genericMessage);
	}

	@Transactional(readOnly = true)
	public ValidateResetTokenResponse validateResetToken(String rawToken) {
		requireValidResetToken(rawToken);
		return new ValidateResetTokenResponse(true, "Reset token is valid.");
	}

	@Transactional
	public void resetPassword(ResetPasswordRequest request) {
		PasswordResetToken resetToken = requireValidResetToken(request.token());
		PasswordValidator.validate(request.newPassword());

		User user = resetToken.getUser();
		if (!user.isActive()) {
			throw BusinessRuleException.forbidden(
					"ACCOUNT_DISABLED",
					"Your account has been disabled. Contact the Landlord."
			);
		}
		if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
			throw BusinessRuleException.unprocessable(
					"SAME_AS_CURRENT_PASSWORD",
					"New password must be different from your current password."
			);
		}

		Instant now = clock.instant();
		user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		userRepository.save(user);

		resetToken.setUsedAt(now);
		resetTokenRepository.save(resetToken);
	}

	private PasswordResetToken requireValidResetToken(String rawToken) {
		if (rawToken == null || rawToken.isBlank()) {
			throw BusinessRuleException.badRequest("INVALID_RESET_TOKEN", "Password reset token is missing or invalid.");
		}
		String hash = hashToken(rawToken.trim());
		PasswordResetToken token = resetTokenRepository.findByTokenHash(hash)
				.orElseThrow(() -> BusinessRuleException.badRequest(
						"INVALID_RESET_TOKEN",
						"Password reset link is invalid."
				));
		if (token.isUsed()) {
			throw new BusinessRuleException(
					"RESET_TOKEN_USED",
					"This password reset link has already been used.",
					HttpStatus.GONE
			);
		}
		if (token.isExpired(clock.instant())) {
			throw new BusinessRuleException(
					"RESET_TOKEN_EXPIRED",
					"This password reset link has expired. Please request a new one.",
					HttpStatus.GONE
			);
		}
		return token;
	}

	private void sendResetEmailOrLog(User user, String resetLink) {
		JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
		if (mailSender == null) {
			log.error("MailSender bean unavailable while SMTP host is configured; cannot send password reset email to {}", user.getEmail());
			return;
		}
		try {
			SimpleMailMessage msg = new SimpleMailMessage();
			if (!mailFrom.isEmpty()) {
				msg.setFrom(mailFrom);
			}
			msg.setTo(user.getEmail());
			msg.setSubject("Rizwill Apartelle - Password Reset");
			msg.setText("Hello " + user.getFullName() + ",\n\n"
					+ "Use this single-use link to reset your password (valid for 30 minutes):\n"
					+ resetLink + "\n\n"
					+ "If you did not request this, you may ignore this email.");
			mailSender.send(msg);
			log.info("Dispatched password reset email to {}", user.getEmail());
		} catch (Exception ex) {
			log.error("Failed to dispatch password reset email to {}: {}", user.getEmail(), ex.getMessage());
		}
	}

	private String generateRawToken() {
		byte[] bytes = new byte[32];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	public static String hashToken(String rawToken) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 unavailable", ex);
		}
	}

	private static String resolveFrontendBaseUrl(String configuredUrl) {
		if (configuredUrl != null) {
			for (String candidate : configuredUrl.split(",")) {
				String trimmed = candidate.trim();
				if (!trimmed.isEmpty()) {
					while (trimmed.endsWith("/")) {
						trimmed = trimmed.substring(0, trimmed.length() - 1);
					}
					return trimmed;
				}
			}
		}
		return "http://localhost:5173";
	}

	private static String normalizeEmail(String email) {
		return NameNormalizer.normalizeEmail(email);
	}
}
