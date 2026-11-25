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
}
