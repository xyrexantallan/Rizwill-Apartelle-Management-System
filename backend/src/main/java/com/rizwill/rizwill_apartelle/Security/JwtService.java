package com.rizwill.rizwill_apartelle.Security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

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

	private final SecretKey signingKey;
	private final long expirationMs;
	private final Clock clock;

	public JwtService(AppProperties appProperties, Clock clock) {
		this.clock = clock;
		this.expirationMs = appProperties.getJwt().getExpirationMs();
		String secret = appProperties.getJwt().getSecret();
		if (secret == null || secret.isBlank()) {
			throw new IllegalStateException("app.jwt.secret must be configured");
		}
		byte[] raw = secret.getBytes(StandardCharsets.UTF_8);
		if (raw.length < 32) {
			raw = sha256(raw);
		}
		this.signingKey = Keys.hmacShaKeyFor(raw);
	}

	public String generateToken(User user) {
		Instant now = clock.instant();
		Instant expiry = now.plusMillis(expirationMs);
		return Jwts.builder()
				.subject(String.valueOf(user.getId()))
				.claim(CLAIM_EMAIL, user.getEmail())
				.claim(CLAIM_ROLE, user.getRole().name())
				.claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
				.issuedAt(Date.from(now))
				.expiration(Date.from(expiry))
				.signWith(signingKey)
				.compact();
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

	private static byte[] sha256(byte[] input) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(input);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 algorithm unavailable", e);
		}
	}
}
