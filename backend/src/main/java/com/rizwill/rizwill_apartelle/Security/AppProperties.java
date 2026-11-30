package com.rizwill.rizwill_apartelle.Security;

import java.math.BigDecimal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

	private final Jwt jwt = new Jwt();
	private final Landlord landlord = new Landlord();
	private final Repair repair = new Repair();
	private final Frontend frontend = new Frontend();
	private final Cors cors = new Cors();
	private final Auth auth = new Auth();

	public Jwt getJwt() {
		return jwt;
	}

	public Landlord getLandlord() {
		return landlord;
	}

	public Repair getRepair() {
		return repair;
	}

	public Frontend getFrontend() {
		return frontend;
	}

	public Cors getCors() {
		return cors;
	}

	public Auth getAuth() {
		return auth;
	}

	public static class Jwt {
		private String secret;
		private long expirationMs = 43200000L;

		public String getSecret() {
			return secret;
		}

		public void setSecret(String secret) {
			this.secret = secret;
		}

		public long getExpirationMs() {
			return expirationMs;
		}

		public void setExpirationMs(long expirationMs) {
			this.expirationMs = expirationMs;
		}
	}

	public static class Landlord {
		private String email;
		private String password;
		private String name;
		private boolean mustChangePassword = true;

		public String getEmail() {
			return email;
		}

		public void setEmail(String email) {
			this.email = email;
		}

		public String getPassword() {
			return password;
		}

		public void setPassword(String password) {
			this.password = password;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public boolean isMustChangePassword() {
			return mustChangePassword;
		}

		public void setMustChangePassword(boolean mustChangePassword) {
			this.mustChangePassword = mustChangePassword;
		}
	}

	public static class Repair {
		private BigDecimal autoApproveLimit = new BigDecimal("500.00");

		public BigDecimal getAutoApproveLimit() {
			return autoApproveLimit;
		}

		public void setAutoApproveLimit(BigDecimal autoApproveLimit) {
			this.autoApproveLimit = autoApproveLimit;
		}
	}

	public static class Frontend {
		private String url = "http://localhost:5173";

		public String getUrl() {
			return url;
		}

		public void setUrl(String url) {
			this.url = url;
		}
	}

	public static class Cors {
		private boolean allowLocalhost = false;

		public boolean isAllowLocalhost() {
			return allowLocalhost;
		}

		public void setAllowLocalhost(boolean allowLocalhost) {
			this.allowLocalhost = allowLocalhost;
		}
	}

	public static class Auth {
		private final RateLimit rateLimit = new RateLimit();

		public RateLimit getRateLimit() {
			return rateLimit;
		}

		public static class RateLimit {
			private boolean enabled = true;
			private int loginMaxAttempts = 20;
			private int resetMaxAttempts = 10;
			private long windowSeconds = 60;

			public boolean isEnabled() {
				return enabled;
			}

			public void setEnabled(boolean enabled) {
				this.enabled = enabled;
			}

			public int getLoginMaxAttempts() {
				return loginMaxAttempts;
			}

			public void setLoginMaxAttempts(int loginMaxAttempts) {
				this.loginMaxAttempts = loginMaxAttempts;
			}

			public int getResetMaxAttempts() {
				return resetMaxAttempts;
			}

			public void setResetMaxAttempts(int resetMaxAttempts) {
				this.resetMaxAttempts = resetMaxAttempts;
			}

			public long getWindowSeconds() {
				return windowSeconds;
			}

			public void setWindowSeconds(long windowSeconds) {
				this.windowSeconds = windowSeconds;
			}
		}
	}
}
