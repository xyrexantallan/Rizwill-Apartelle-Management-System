package com.rizwill.rizwill_apartelle.auth;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;
import com.rizwill.rizwill_apartelle.Service.AuditService;
import com.rizwill.rizwill_apartelle.Service.AppSettingService;
import com.rizwill.rizwill_apartelle.Service.AuthService;
import com.rizwill.rizwill_apartelle.Entity.PasswordResetToken;
import com.rizwill.rizwill_apartelle.Repository.PasswordResetTokenRepository;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthUserAuditIntegrationTest {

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
	private AuditLogRepository auditLogRepository;

	@Autowired
	private AuditService auditService;

	@Autowired
	private AppSettingService appSettingService;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private MockMvc mockMvc;

	@BeforeEach
	void setUp() {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		// Ensure bootstrapped landlord is in a clean active state for each test
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlord.setFullName("Test Landlord");
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		landlord.setFailedLoginAttempts(0);
		landlord.setLockedUntil(null);
		userRepository.save(landlord);
	}

	@Test
	void landlordBootstrappedAndRepairLimitSeeded() throws Exception {
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		assertThat(landlord.getRole()).isEqualTo(Role.LANDLORD);
		assertThat(landlord.isActive()).isTrue();
		assertThat(landlord.isMustChangePassword()).isFalse();

		assertThat(appSettingService.getRepairAutoApproveLimit()).isEqualByComparingTo("500.00");

		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		mockMvc.perform(get("/api/settings")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].settingKey").value("repair_auto_approve_limit"))
				.andExpect(jsonPath("$[0].settingValue").value("500.00"));

		// Update setting as Landlord
		mockMvc.perform(put("/api/settings/repair_auto_approve_limit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "750"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.settingValue").value("750.00"));
		assertThat(appSettingService.getRepairAutoApproveLimit()).isEqualByComparingTo(new BigDecimal("750.00"));

		// Restore default
		mockMvc.perform(put("/api/settings/repair_auto_approve_limit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "500.00"))))
				.andExpect(status().isOk());
	}

	@Test
	void loginWrongPasswordAndLockoutAfterFiveFailures() throws Exception {
		String email = "lockout.caretaker@test.local";
		String pass = "Care@1234!";
		createCaretakerViaApi(loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS), "Lockout Caretaker", email, pass);

		// 4 wrong attempts -> 401 INVALID_CREDENTIALS, not yet locked
		for (int i = 1; i <= 4; i++) {
			mockMvc.perform(post("/api/auth/login")
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "Wrong@123!"))))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
					.andExpect(jsonPath("$.details.failedAttempts").value(i))
					.andExpect(jsonPath("$.details.locked").value(false));
		}

		// 5th wrong attempt -> 401 INVALID_CREDENTIALS and account becomes locked
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "Wrong@123!"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
				.andExpect(jsonPath("$.details.failedAttempts").value(5))
				.andExpect(jsonPath("$.details.locked").value(true));

		// 6th attempt even with CORRECT password -> 423 ACCOUNT_LOCKED
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", pass))))
				.andExpect(status().isLocked())
				.andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
	}

	@Test
	void disabledAccountChecksPasswordFirstAndImmediatelyInvalidatesActiveSession() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		String email = "disabled.caretaker@test.local";
		String pass = "Care@1234!";
		long caretakerId = createCaretakerViaApi(landlordToken, "Disabled Caretaker", email, pass);

		// Caretaker logs in and accesses /api/account successfully
		String caretakerToken = loginAndGetToken(email, pass);
		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.email").value(email));

		// Landlord disables caretaker
		mockMvc.perform(post("/api/users/" + caretakerId + "/disable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(false));

		// Immediate sign-out: existing JWT is immediately rejected with 401
		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

		// CRITICAL RULE: Wrong password on disabled account MUST return 401 (password checked FIRST!)
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "WrongPass@1"))))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

		// Correct password on disabled account MUST return 403 ACCOUNT_DISABLED
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", pass))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
				.andExpect(jsonPath("$.message").value("Your account has been disabled. Contact the Landlord."));

		// Re-enable caretaker: old pre-disable token STILL rejected due to tokenVersion bump!
		mockMvc.perform(post("/api/users/" + caretakerId + "/enable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.active").value(true));

		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));

		// Fresh login works after re-enable
		String freshToken = loginAndGetToken(email, pass);
		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + freshToken))
				.andExpect(status().isOk());
	}

	@Test
	void logoutRevokesJwtImmediately() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		String email = "logout.caretaker@test.local";
		String pass = "Care@1234!";
		createCaretakerViaApi(landlordToken, "Logout Caretaker", email, pass);

		String token = loginAndGetToken(email, pass);
		mockMvc.perform(post("/api/auth/logout")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
	}

	@Test
	void passwordResetSingleUseAndExpiryDeniedRules() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		String email = "reset.caretaker@test.local";
		String pass = "Care@1234!";
		createCaretakerViaApi(landlordToken, "Reset Caretaker", email, pass);

		// Request reset -> returns devResetToken & devResetLink in prototype (no SMTP) mode
		MvcResult forgotRes = mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.devResetToken").isNotEmpty())
				.andExpect(jsonPath("$.devResetLink").isNotEmpty())
				.andReturn();

		JsonNode forgotJson = objectMapper.readTree(forgotRes.getResponse().getContentAsString());
		String rawToken = forgotJson.get("devResetToken").asString();

		// Validate token succeeds
		mockMvc.perform(get("/api/auth/validate-reset-token").param("token", rawToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valid").value(true));

		// Weak password rejected (token stays usable)
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", "weak"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

		// Valid reset succeeds
		String newPass = "NewPass@2026!";
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", newPass))))
				.andExpect(status().isOk());

		// Login with new password works and mustChangePassword is now false
		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", newPass))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.user.mustChangePassword").value(false));

		// Re-using the SAME token -> DENIED 410 RESET_TOKEN_USED
		mockMvc.perform(get("/api/auth/validate-reset-token").param("token", rawToken))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_USED"));

		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("token", rawToken, "newPassword", "Another@2026!"))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_USED"));

		// Expired token -> DENIED 410 RESET_TOKEN_EXPIRED
		User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
		String expiredRaw = "expired-raw-token-value-12345";
		PasswordResetToken expiredEntity = new PasswordResetToken(
				user,
				AuthService.hashToken(expiredRaw),
				Instant.now().minus(1, ChronoUnit.MINUTES),
				Instant.now().minus(31, ChronoUnit.MINUTES)
		);
		resetTokenRepository.save(expiredEntity);

		mockMvc.perform(get("/api/auth/validate-reset-token").param("token", expiredRaw))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_EXPIRED"));

		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("token", expiredRaw, "newPassword", "Another@2026!"))))
				.andExpect(status().isGone())
				.andExpect(jsonPath("$.code").value("RESET_TOKEN_EXPIRED"));
	}

	@Test
	void userManagementDeniedRulesAndRoleEnforcement() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();

		// DENIED: disabling Landlord account
		mockMvc.perform(post("/api/users/" + landlord.getId() + "/disable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DISABLE_LANDLORD"));

		// DENIED: weak password on create
		mockMvc.perform(post("/api/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Weak Pass Caretaker",
								"email", "weak@test.local",
								"temporaryPassword", "password123"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

		// Create two caretakers
		long c1Id = createCaretakerViaApi(landlordToken, "Caretaker One", "c1@test.local", "Temp@1234!");
		long c2Id = createCaretakerViaApi(landlordToken, "Caretaker Two", "c2@test.local", "Temp@1234!");

		// DENIED: duplicate email (case-insensitive) on create
		mockMvc.perform(post("/api/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Duplicate Caretaker",
								"email", "C1@TEST.LOCAL",
								"temporaryPassword", "Temp@1234!"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		// DENIED: duplicate email on update user
		mockMvc.perform(put("/api/users/" + c2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Caretaker Two Updated",
								"email", "C1@test.local"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		// Caretaker RBAC: DENIED 403 on User Management, Audit Trail, and updating Settings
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
								"temporaryPassword", "Temp@1234!"
						))))
				.andExpect(status().isForbidden());

		mockMvc.perform(get("/api/audit-logs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(put("/api/settings/repair_auto_approve_limit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "9999.00"))))
				.andExpect(status().isForbidden());

		// Caretaker My Account: DENIED duplicate email
		mockMvc.perform(put("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Caretaker One",
								"email", "C2@TEST.LOCAL"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_EMAIL"));

		// Caretaker Change Password: wrong current password denied, valid clears mustChangePassword & rotates token
		mockMvc.perform(post("/api/account/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"currentPassword", "Wrong@1234!",
								"newPassword", "Better@1234!"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));

		MvcResult changeRes = mockMvc.perform(post("/api/account/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"currentPassword", "Temp@1234!",
								"newPassword", "Better@1234!"
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.user.mustChangePassword").value(false))
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andReturn();

		String rotatedToken = objectMapper.readTree(changeRes.getResponse().getContentAsString()).get("token").asString();
		// Old token invalidated
		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + c1Token))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
		// New token works
		mockMvc.perform(get("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + rotatedToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(c1Id));

		// Users are never deleted (DELETE /api/users/{id} -> 405)
		mockMvc.perform(delete("/api/users/" + c1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isMethodNotAllowed());
	}

	@Test
	void auditLogsRecordedAtomicallyFilteredAndImmutable() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();

		long caretakerId = createCaretakerViaApi(landlordToken, "Audit Target", "audit.target@test.local", "Temp@1234!");

		mockMvc.perform(post("/api/users/" + caretakerId + "/disable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/users/" + caretakerId + "/enable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());

		// Verify all 3 audit entries exist for this caretaker
		List<AuditLog> entries = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.USER && Long.valueOf(caretakerId).equals(l.getEntityId()))
				.toList();
		assertThat(entries).extracting(AuditLog::getAction)
				.containsExactlyInAnyOrder(AuditAction.USER_CREATE, AuditAction.USER_DISABLE, AuditAction.USER_ENABLE);

		// Filter via GET /api/audit-logs
		mockMvc.perform(get("/api/audit-logs")
						.param("action", "USER_DISABLE")
						.param("entityType", "USER")
						.param("search", "audit.target@test.local")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].action").value("USER_DISABLE"))
				.andExpect(jsonPath("$.content[0].performedById").value(landlord.getId()));

		// Immutability: no POST / PUT / DELETE endpoints on /api/audit-logs
		mockMvc.perform(post("/api/audit-logs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isMethodNotAllowed());

		mockMvc.perform(delete("/api/audit-logs/" + entries.get(0).getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNotFound());

		// Atomicity: AuditLog rolls back when enclosing transaction rolls back
		long countBefore = auditLogRepository.count();
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		try {
			tx.executeWithoutResult(status -> {
				auditService.record(
						landlord,
						AuditAction.USER_CREATE,
						AuditEntityType.USER,
						999999L,
						"Should roll back atomically",
						null,
						Map.of("rollback", true)
				);
				throw new IllegalStateException("Simulated business failure");
			});
		} catch (IllegalStateException expected) {
			// expected
		}
		assertThat(auditLogRepository.count()).isEqualTo(countBefore);
	}

	@Test
	void accountValidationPasswordReuseAndExtendedAuditing() throws Exception {
		String landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();

		// Invalid user names on create -> 422 INVALID_USER_NAME
		for (String badName : List.of("12345", "A", "!!!")) {
			mockMvc.perform(post("/api/users")
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(Map.of(
									"fullName", badName,
									"email", "badname@test.local",
									"temporaryPassword", "Temp@1234!"
							))))
					.andExpect(status().isUnprocessableContent())
					.andExpect(jsonPath("$.code").value("INVALID_USER_NAME"));
		}

		// Oversized (> 72 bytes) password -> 422 PASSWORD_TOO_LONG
		String longPassword = "Aa1!" + "x".repeat(70);
		mockMvc.perform(post("/api/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Long Pass User",
								"email", "longpass@test.local",
								"temporaryPassword", longPassword
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));

		// Create valid caretaker
		String initPass = "Initial@1234!";
		long targetId = createCaretakerViaApi(landlordToken, "Editable Caretaker", "editable.caretaker@test.local", initPass);

		// Invalid user name on PUT /api/users/{id} -> 422 INVALID_USER_NAME
		mockMvc.perform(put("/api/users/" + targetId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "999",
								"email", "editable.caretaker@test.local"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_USER_NAME"));

		// Valid edit records USER_EDIT audit entry
		mockMvc.perform(put("/api/users/" + targetId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "  Editable   Caretaker  ",
								"email", "editable.caretaker@test.local"
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Editable Caretaker"));

		List<AuditLog> editEntries = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.USER
						&& Long.valueOf(targetId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.USER_EDIT)
				.toList();
		assertThat(editEntries).hasSize(1);

		// Issuing temp password for Landlord account -> 422 CANNOT_SET_LANDLORD_TEMP_PASSWORD
		mockMvc.perform(post("/api/users/" + landlord.getId() + "/temp-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", "NewTemp@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_SET_LANDLORD_TEMP_PASSWORD"));

		// Disable caretaker, then issuing temp password -> 422 ACCOUNT_DISABLED
		mockMvc.perform(post("/api/users/" + targetId + "/disable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/users/" + targetId + "/temp-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", "NewTemp@1234!"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

		// Re-enable and issue temporary password -> 200 OK + USER_TEMP_PASSWORD audit entry without secret leak
		mockMvc.perform(post("/api/users/" + targetId + "/enable")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk());

		String issuedTempPass = "Reissued@9876!";
		mockMvc.perform(post("/api/users/" + targetId + "/temp-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("temporaryPassword", issuedTempPass))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.mustChangePassword").value(true));

		List<AuditLog> tempPwdEntries = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.USER
						&& Long.valueOf(targetId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.USER_TEMP_PASSWORD)
				.toList();
		assertThat(tempPwdEntries).hasSize(1);
		AuditLog tempLog = tempPwdEntries.get(0);
		assertThat(tempLog.getDescription()).doesNotContain(issuedTempPass);
		assertThat(tempLog.getOldValues()).doesNotContain(issuedTempPass);
		assertThat(tempLog.getNewValues()).doesNotContain(issuedTempPass);

		// Caretaker password reuse on /api/account/change-password -> 422 SAME_AS_CURRENT_PASSWORD
		String caretakerToken = loginAndGetToken("editable.caretaker@test.local", issuedTempPass);
		mockMvc.perform(post("/api/account/change-password")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"currentPassword", issuedTempPass,
								"newPassword", issuedTempPass
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_AS_CURRENT_PASSWORD"));

		// Own account invalid fullName -> 422 INVALID_USER_NAME; valid update creates USER_EDIT audit
		mockMvc.perform(put("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "1",
								"email", "editable.caretaker@test.local"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_USER_NAME"));

		mockMvc.perform(put("/api/account")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Edited Self Name",
								"email", "editable.caretaker@test.local"
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.fullName").value("Edited Self Name"));

		// Forgot password & reset with same current password -> 422 SAME_AS_CURRENT_PASSWORD, token stays valid
		MvcResult forgotRes = mockMvc.perform(post("/api/auth/forgot-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "editable.caretaker@test.local"))))
				.andExpect(status().isOk())
				.andReturn();
		String resetToken = objectMapper.readTree(forgotRes.getResponse().getContentAsString())
				.get("devResetToken").asString();

		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"token", resetToken,
								"newPassword", issuedTempPass
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_AS_CURRENT_PASSWORD"));

		// Same reset token still succeeds with a distinct new password
		mockMvc.perform(post("/api/auth/reset-password")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"token", resetToken,
								"newPassword", "FreshReset@2026!"
						))))
				.andExpect(status().isOk());

		// Audit trail invalid date range -> 422 INVALID_DATE_RANGE
		mockMvc.perform(get("/api/audit-logs")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
	}

	private String loginAndGetToken(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}

	private long createCaretakerViaApi(String landlordToken, String fullName, String email, String tempPassword) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/users")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", fullName,
								"email", email,
								"temporaryPassword", tempPassword
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.role").value("CARETAKER"))
				.andExpect(jsonPath("$.mustChangePassword").value(true))
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}
}
