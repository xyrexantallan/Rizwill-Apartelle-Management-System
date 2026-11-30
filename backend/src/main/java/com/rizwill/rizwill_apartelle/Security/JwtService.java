package com.rizwill.rizwill_apartelle.Security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import javax.crypto.SecretKey;

import com.rizwill.rizwill_apartelle.Entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

	public static final String CLAIM_EMAIL = "email";
	public static final String CLAIM_ROLE = "role";
	public static final String CLAIM_TOKEN_VERSION = "tv";

	private static final int MIN_SECRET_BYTES = 32;
	private static final List<String> PLACEHOLDER_MARKERS = List.of(
			"change-this",
			"change-me",
			"changeme",
			"placeholder",
			"replace-me",
			"your-secret",
			"your_secret",
			"secret-key-here",
			"default-secret"
	);

	private final SecretKey signingKey;
	private final long expirationMs;
	private final Clock clock;

	public JwtService(AppProperties appProperties, Clock clock) {
		this.clock = clock;
		this.expirationMs = appProperties.getJwt().getExpirationMs();
		String secret = appProperties.getJwt().getSecret();
		validateSecret(secret);
		byte[] raw = secret.getBytes(StandardCharsets.UTF_8);
		this.signingKey = Keys.hmacShaKeyFor(raw);
	}

	public static void validateSecret(String secret) {
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException("app.jwt.secret must be configured");
		}
		String trimmed = secret.trim();
		String lower = trimmed.toLowerCase(Locale.ROOT);
		for (String marker : PLACEHOLDER_MARKERS) {
			if (lower.contains(marker)) {
				throw new IllegalStateException("app.jwt.secret must not use a placeholder or default value");
			}
		}
		byte[] raw = secret.getBytes(StandardCharsets.UTF_8);
		if (raw.length < MIN_SECRET_BYTES) {
			throw new IllegalStateException("app.jwt.secret must be at least 32 UTF-8 bytes long");
		}
	}

	public TokenResult issueToken(User user) {
		Instant now = clock.instant();
		Instant expiry = now.plusMillis(expirationMs);
		String token = Jwts.builder()
				.subject(String.valueOf(user.getId()))
				.claim(CLAIM_EMAIL, user.getEmail())
				.claim(CLAIM_ROLE, user.getRole().name())
				.claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
				.issuedAt(Date.from(now))
				.expiration(Date.from(expiry))
				.signWith(signingKey)
				.compact();
		return new TokenResult(token, expiry);
	}

	public String generateToken(User user) {
		return issueToken(user).token();
	}

	public Claims parseClaims(String token) {
		return Jwts.parser()
				.verifyWith(signingKey)
				.clock(() -> Date.from(clock.instant()))
				.build()
				.parseSignedClaims(token)
				.getPayload();
	}

	public Long extractUserId(Claims claims) {
		return Long.valueOf(claims.getSubject());
	}

	public long extractTokenVersion(Claims claims) {
		Number tv = claims.get(CLAIM_TOKEN_VERSION, Number.class);
		return tv != null ? tv.longValue() : -1L;
	}

	public record TokenResult(String token, Instant expiresAt) {
	}
}
