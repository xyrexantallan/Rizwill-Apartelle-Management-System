package com.rizwill.rizwill_apartelle.Security;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Simple in-memory fixed-window rate limiter for public authentication endpoints.
 */
@Component
public class AuthRateLimiter {

	private static final int PRUNE_THRESHOLD = 1024;

	private final AppProperties appProperties;
	private final Clock clock;
	private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

	public AuthRateLimiter(AppProperties appProperties, Clock clock) {
		this.appProperties = appProperties;
		this.clock = clock;
	}

	public void checkLogin(HttpServletRequest request) {
		check("login", resolveClientKey(request), appProperties.getAuth().getRateLimit().getLoginMaxAttempts());
	}

	public void checkForgotPassword(HttpServletRequest request) {
		check("forgot-password", resolveClientKey(request), appProperties.getAuth().getRateLimit().getResetMaxAttempts());
	}

	public void checkValidateResetToken(HttpServletRequest request) {
		check("validate-reset-token", resolveClientKey(request), appProperties.getAuth().getRateLimit().getResetMaxAttempts());
	}

	public void checkResetPassword(HttpServletRequest request) {
		check("reset-password", resolveClientKey(request), appProperties.getAuth().getRateLimit().getResetMaxAttempts());
	}

	public void clear() {
		counters.clear();
	}

	void check(String bucket, String clientKey, int maxAttempts) {
		AppProperties.Auth.RateLimit cfg = appProperties.getAuth().getRateLimit();
		if (!cfg.isEnabled() || maxAttempts <= 0 || cfg.getWindowSeconds() <= 0) {
			return;
		}
		Instant now = clock.instant();
		long windowMillis = cfg.getWindowSeconds() * 1000L;
		if (counters.size() >= PRUNE_THRESHOLD) {
			pruneExpired(now, windowMillis);
		}
		String key = bucket + ":" + clientKey;
		WindowCounter counter = counters.computeIfAbsent(key, ignored -> new WindowCounter(now));
		boolean allowed = counter.tryAcquire(now, windowMillis, maxAttempts);
		if (!allowed) {
			throw new BusinessRuleException(
					"RATE_LIMIT_EXCEEDED",
					"Too many requests. Please wait a moment and try again.",
					HttpStatus.TOO_MANY_REQUESTS
			);
		}
	}

	private void pruneExpired(Instant now, long windowMillis) {
		counters.entrySet().removeIf(entry -> entry.getValue().isExpired(now, windowMillis));
	}

	private static String resolveClientKey(HttpServletRequest request) {
		if (request == null || request.getRemoteAddr() == null || request.getRemoteAddr().isBlank()) {
			return "unknown";
		}
		return request.getRemoteAddr();
	}

	private static final class WindowCounter {
		private Instant windowStart;
		private int count;

		private WindowCounter(Instant windowStart) {
			this.windowStart = windowStart;
		}

		private synchronized boolean tryAcquire(Instant now, long windowMillis, int maxAttempts) {
			if (now.toEpochMilli() - windowStart.toEpochMilli() >= windowMillis) {
				windowStart = now;
				count = 0;
			}
			if (count >= maxAttempts) {
				return false;
			}
			count++;
			return true;
		}

		private synchronized boolean isExpired(Instant now, long windowMillis) {
			return now.toEpochMilli() - windowStart.toEpochMilli() >= windowMillis;
		}
	}
}
