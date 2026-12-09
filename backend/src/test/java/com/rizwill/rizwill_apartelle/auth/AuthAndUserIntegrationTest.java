package com.rizwill.rizwill_apartelle.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.PasswordResetToken;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Repository.PasswordResetTokenRepository;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
import com.rizwill.rizwill_apartelle.Security.AuthRateLimiter;
import com.rizwill.rizwill_apartelle.Service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthAndUserIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";

	@Autowired
	private WebApplicationContext wac;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordResetTokenRepository resetTokenRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private AppProperties appProperties;

	@Autowired
	private AuthRateLimiter authRateLimiter;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Test Landlord");
			u.setEmail(LANDLORD_EMAIL);
			u.setRole(Role.LANDLORD);
			return u;
		});
		landlord.setFullName("Test Landlord");
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		userRepository.save(landlord);
	}

	@Test
	void landlordLoginAndValidationEnforced() throws Exception {
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		assertThat(landlord.getRole()).isEqualTo(Role.LANDLORD);
		assertThat(landlord.isActive()).isTrue();

		String email = "logincheck.caretaker@test.local";
		String pass = "Care@1234!";
		createCaretakerViaApi(loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS), "Login Check Caretaker", email, pass);

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", "nobody@test.local", "password", "Wrong@123!"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.message").value("Invalid email or password."));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "Wrong@123!"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "X".repeat(80)))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
	}

	@Test
	void disabledAccountChecksPasswordFirstAndBlocksActiveJwtImmediately() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		String email = "disabled.caretaker@test.local";
		String pass = "Care@1234!";
		long caretakerId = createCaretakerViaApi(landlordToken, "Disabled Caretaker", email, pass);

		String caretakerToken = loginAndGetToken(email, pass);
		mockMvc.perform(get("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(email));

		mockMvc.perform(post("/api/users/" + caretakerId + "/disable")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		mockMvc.perform(get("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "WrongPass@1"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", pass))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
				.andExpect(jsonPath("$.message").value("Your account has been disabled. Contact the Landlord."));

		mockMvc.perform(post("/api/users/" + caretakerId + "/enable")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(true));

		String freshToken = loginAndGetToken(email, pass);
		mockMvc.perform(get("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/auth/logout")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken))
				.andExpect(status().isOk());
	}

	@Test
	void passwordResetSingleUseAndExpiryDeniedRules() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		String email = "reset.caretaker@test.local";
		String pass = "Care@1234!";
		createCaretakerViaApi(landlordToken, "Reset Caretaker", email, pass);

		mockMvc.perform(post("/api/auth/forgot-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.devResetToken").doesNotExist())
				.andExpect(jsonPath("$.devResetLink").doesNotExist());

		User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();

		String rawToken = "known-test-reset-token-value-12345";
		resetTokenRepository.save(new PasswordResetToken(
				user,
				AuthService.hashToken(rawToken),
				Instant.now().plus(30, ChronoUnit.MINUTES),
				Instant.now()));

		mockMvc.perform(get("/api/auth/validate-reset-token").param("token", rawToken))
				.andExpect(status().isMethodNotAllowed());

		mockMvc.perform(post("/api/auth/validate-reset-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valid").value(true));

		mockMvc.perform(post("/api/auth/reset-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", "weak"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

		mockMvc.perform(post("/api/auth/reset-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", pass))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_AS_CURRENT_PASSWORD"));

		String newPass = "NewPass@2026!";
		mockMvc.perform(post("/api/auth/reset-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", newPass))))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", newPass))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.expiresAt").isNotEmpty())
				.andExpect(jsonPath("$.token").isNotEmpty());

		mockMvc.perform(post("/api/auth/validate-reset-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_USED"));

		mockMvc.perform(post("/api/auth/reset-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", "Another@2026!"))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_USED"));

		String expiredRaw = "expired-raw-token-value-12345";
		resetTokenRepository.save(new PasswordResetToken(
				user,
				AuthService.hashToken(expiredRaw),
				Instant.now().minus(1, ChronoUnit.MINUTES),
				Instant.now().minus(31, ChronoUnit.MINUTES)));

		mockMvc.perform(post("/api/auth/validate-reset-token")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", expiredRaw))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_EXPIRED"));

		mockMvc.perform(post("/api/auth/reset-password")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("token", expiredRaw, "newPassword", "Another@2026!"))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_EXPIRED"));
	}

	@Test
	void userManagementAccountUpdatesAndRbacEnforced() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();

		mockMvc.perform(post("/api/users/" + landlord.getId() + "/disable")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DISABLE_LANDLORD"));

		mockMvc.perform(post("/api/users/" + landlord.getId() + "/temp-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", "NewTemp@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_SET_LANDLORD_TEMP_PASSWORD"));

		for (String badName : List.of("12345", "A", "!!!")) {
			mockMvc.perform(post("/api/users")
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(Map.of(
							"fullName", badName,
							"email", "badname@test.local",
							"temporaryPassword", "Temp@1234!"))))
					.andExpect(status().isUnprocessableContent())
					.andExpect(jsonPath("$.code").value("INVALID_USER_NAME"));
		}

		mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Weak Pass Caretaker",
						"email", "weak@test.local",
						"temporaryPassword", "password123"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

		mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Long Pass User",
						"email", "longpass@test.local",
						"temporaryPassword", "Aa1!" + "x".repeat(70)))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));

		long c1Id = createCaretakerViaApi(landlordToken, "Caretaker One", "c1@test.local", "Temp@1234!");
		long c2Id = createCaretakerViaApi(landlordToken, "Caretaker Two", "c2@test.local", "Temp@1234!");

		mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Duplicate Caretaker",
						"email", "C1@TEST.LOCAL",
						"temporaryPassword", "Temp@1234!"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		mockMvc.perform(put("/api/users/" + c2Id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Caretaker Two Updated",
						"email", "C1@test.local"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		mockMvc.perform(post("/api/users/" + c2Id + "/disable")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/users/" + c2Id + "/temp-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", "NewTemp@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

		mockMvc.perform(post("/api/users/" + c2Id + "/enable")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());
		mockMvc.perform(post("/api/users/" + c2Id + "/temp-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", "Reissued@9876!"))))
				.andExpect(status().isOk());

		mockMvc.perform(delete("/api/users/" + c1Id)
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isMethodNotAllowed());

		String c1Token = loginAndGetToken("c1@test.local", "Temp@1234!");

		mockMvc.perform(get("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Sneaky",
						"email", "sneaky@test.local",
						"temporaryPassword", "Temp@1234!"))))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/actuator")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/account/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"currentPassword", "Wrong@1234!",
						"newPassword", "Better@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));

		mockMvc.perform(post("/api/account/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"currentPassword", "Temp@1234!",
						"newPassword", "Temp@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_AS_CURRENT_PASSWORD"));

		MvcResult changeRes = mockMvc.perform(post("/api/account/change-password")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"currentPassword", "Temp@1234!",
						"newPassword", "Better@1234!"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.expiresAt").isNotEmpty())
				.andReturn();
		String newToken = objectMapper.readTree(changeRes.getResponse().getContentAsString()).get("token").asString();

		mockMvc.perform(put("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Caretaker One",
						"email", "C2@TEST.LOCAL"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_REQUIRED"));

		mockMvc.perform(put("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Caretaker One",
						"email", "C2@TEST.LOCAL",
						"currentPassword", "Better@1234!"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		mockMvc.perform(put("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", "Caretaker One Renamed",
						"email", "c1@test.local"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.user.fullName").value("Caretaker One Renamed"))
				.andExpect(jsonPath("$.token").isNotEmpty());
	}

	@Test
	void securityHeadersAndAuthRateLimitingEnforced() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);

		mockMvc.perform(get("/api/account")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
				.andExpect(header().exists("Permissions-Policy"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"));

		int previousLimit = appProperties.getAuth().getRateLimit().getLoginMaxAttempts();
		try {
			authRateLimiter.clear();
			appProperties.getAuth().getRateLimit().setLoginMaxAttempts(2);

			for (int i = 0; i < 2; i++) {
				mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"email", "rate.test@test.local",
								"password", "Wrong@123!"))))
						.andExpect(status().isUnauthorized());
			}

			mockMvc.perform(post("/api/auth/login")
					.contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(Map.of(
							"email", "rate.test@test.local",
							"password", "Wrong@123!"))))
					.andExpect(status().isTooManyRequests())
					.andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
		} finally {
			appProperties.getAuth().getRateLimit().setLoginMaxAttempts(previousLimit);
			authRateLimiter.clear();
		}
	}

	private String loginAndGetToken(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}

	private long createCaretakerViaApi(String landlordToken, String fullName, String email, String tempPassword)
			throws Exception {
		MvcResult res = mockMvc.perform(post("/api/users")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
				.contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of(
						"fullName", fullName,
						"email", email,
						"temporaryPassword", tempPassword))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value("CARETAKER"))
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}
}
