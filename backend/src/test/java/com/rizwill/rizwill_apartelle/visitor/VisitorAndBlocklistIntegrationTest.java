package com.rizwill.rizwill_apartelle.visitor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Repository.BlocklistEntryRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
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
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;

@SpringBootTest
@ActiveProfiles("test")
class VisitorAndBlocklistIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";
	private static final String CARETAKER_EMAIL = "visitor.caretaker@test.local";
	private static final String CARETAKER_PASS = "Care@1234!";

	@Autowired
	private WebApplicationContext wac;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private TenantRepository tenantRepository;

	@Autowired
	private BlocklistEntryRepository blocklistEntryRepository;

	@Autowired
	private VisitorLogRepository visitorLogRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private Clock clock;

	private MockMvc mockMvc;
	private String landlordToken;
	private String caretakerToken;
	private User landlordUser;
	private Tenant activeTenantA;
	private Tenant activeTenantB;
	private Tenant movedOutTenant;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		// Clean only visitor/blocklist tables (shared H2 DB may have bills/repairs referencing other tests' tenants/rooms)
		visitorLogRepository.deleteAll();
		blocklistEntryRepository.deleteAll();

		// Ensure landlord & caretaker users exist and are active
		this.landlordUser = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlordUser.setFullName("Test Landlord");
		landlordUser.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlordUser.setActive(true);
		landlordUser.setFailedLoginAttempts(0);
		landlordUser.setLockedUntil(null);
		userRepository.save(landlordUser);

		User caretaker = userRepository.findByEmailIgnoreCase(CARETAKER_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Front Desk Caretaker");
			u.setEmail(CARETAKER_EMAIL);
			u.setRole(Role.CARETAKER);
			return u;
		});
		caretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		caretaker.setActive(true);
		caretaker.setMustChangePassword(false);
		caretaker.setFailedLoginAttempts(0);
		caretaker.setLockedUntil(null);
		userRepository.save(caretaker);

		this.landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		this.caretakerToken = loginAndGetToken(CARETAKER_EMAIL, CARETAKER_PASS);

		Room room101 = findOrCreateRoom("V101", RoomType.SINGLE, 1, new BigDecimal("5500.00"));
		Room room102 = findOrCreateRoom("V102", RoomType.DOUBLE, 2, new BigDecimal("7500.00"));

		this.activeTenantA = findOrCreateTenant("Maria Clara Reyes", "09178001001", TenantStatus.ACTIVE, room101);
		this.activeTenantB = findOrCreateTenant("Jose Rizal Santos", "09178001002", TenantStatus.ACTIVE, room102);
		this.movedOutTenant = findOrCreateTenant("Former Tenant Cruz", "09178001003", TenantStatus.MOVED_OUT, null);
	}

	@Test
	void blocklistRules_createEditLiftExpiryAndRbac() throws Exception {
		// DENIED: name with fewer than 2 parts (single word, or single word + suffix)
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Juan",
								"reasonCategory", "THEFT",
								"reason", "Suspected theft",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_BLOCKLIST_NAME"));

		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Juan Jr.",
								"reasonCategory", "THEFT",
								"reason", "Suspected theft",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_BLOCKLIST_NAME"));

		// DENIED: digit-only name or too-short reason on blocklist
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "123 456",
								"reasonCategory", "THEFT",
								"reason", "Suspected theft",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_BLOCKLIST_NAME"));

		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Pedro Penduko",
								"reasonCategory", "THEFT",
								"reason", "bad",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REASON_TOO_SHORT"));

		// DENIED: fake phone on blocklist
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Pedro Penduko",
								"contactNumber", "09111111111",
								"reasonCategory", "DISTURBANCE",
								"reason", "Loud disturbance",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		// DENIED: temporary entry without expiresAt or with past date
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Pedro Penduko",
								"reasonCategory", "DISTURBANCE",
								"reason", "Loud disturbance",
								"permanent", false
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("EXPIRY_REQUIRED"));

		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Pedro Penduko",
								"reasonCategory", "DISTURBANCE",
								"reason", "Loud disturbance",
								"permanent", false,
								"expiresAt", LocalDate.now(clock).minusDays(1).toString()
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_EXPIRY_DATE"));

		// ALLOWED: Caretaker creates active permanent blocklist entry with +63 phone & accented name + suffix
		MvcResult createRes = mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "+63 917-222-3344",
								"reasonCategory", "HARASSMENT",
								"reason", "Harassed tenants in hallway",
								"permanent", true
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.normalizedName").value("jose dela cruz"))
				.andExpect(jsonPath("$.contactNumber").value("09172223344"))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.createdByName").value("Front Desk Caretaker"))
				.andReturn();
		long entryId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asLong();

		// DENIED: duplicate active phone (different formatting)
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Different Person",
								"contactNumber", "0917 222 3344",
								"reasonCategory", "OTHER",
								"reason", "Duplicate phone test",
								"permanent", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_BLOCKLIST_PHONE"));

		// DENIED: duplicate active exact normalized name ("Last, First III")
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Dela Cruz, Jose III",
								"contactNumber", "09179998877",
								"reasonCategory", "THEFT",
								"reason", "Duplicate name test",
								"permanent", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_BLOCKLIST_NAME"));

		// Create second active entry so we can test duplicate detection on edit
		MvcResult secondRes = mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Marco Polo",
								"contactNumber", "09183334455",
								"reasonCategory", "UNPAID_DEBT",
								"reason", "Unpaid balance",
								"permanent", false,
								"expiresAt", LocalDate.now(clock).plusDays(30).toString()
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long secondId = objectMapper.readTree(secondRes.getResponse().getContentAsString()).get("id").asLong();

		// DENIED: Caretaker cannot edit blocklist entries -> 403 FORBIDDEN
		mockMvc.perform(put("/api/blocklist/" + entryId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "09172223344",
								"reasonCategory", "DISTURBANCE",
								"reason", "Unauthorized edit",
								"permanent", true
						))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// DENIED: Landlord editing second entry to duplicate first entry's phone or name
		mockMvc.perform(put("/api/blocklist/" + secondId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Marco Polo",
								"contactNumber", "09172223344",
								"reasonCategory", "UNPAID_DEBT",
								"reason", "Attempt duplicate phone",
								"permanent", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_BLOCKLIST_PHONE"));

		// ALLOWED: Landlord edits active entry (keeping own phone/name) -> writes BLOCKLIST_EDIT AuditLog
		mockMvc.perform(put("/api/blocklist/" + entryId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "09172223344",
								"reasonCategory", "DISTURBANCE",
								"reason", "Updated reason after incident report",
								"permanent", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reasonCategory").value("DISTURBANCE"))
				.andExpect(jsonPath("$.reason").value("Updated reason after incident report"));

		List<AuditLog> editAudits = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.BLOCKLIST
						&& Long.valueOf(entryId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.BLOCKLIST_EDIT)
				.toList();
		assertThat(editAudits).hasSize(1);
		assertThat(editAudits.get(0).getOldValues()).contains("HARASSMENT");
		assertThat(editAudits.get(0).getNewValues()).contains("DISTURBANCE");

		// DENIED: Caretaker lifting blocklist entry -> 403 FORBIDDEN
		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Trying to lift"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// DENIED: Landlord lifting without reason or with too-short reason
		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "   "))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "ok"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("LIFT_REASON_TOO_SHORT"));

		// ALLOWED: Landlord lifts active entry -> kept as LIFTED + BLOCKLIST_LIFT AuditLog
		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Settled dispute with landlord"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("LIFTED"))
				.andExpect(jsonPath("$.liftedByName").value("Test Landlord"))
				.andExpect(jsonPath("$.liftReason").value("Settled dispute with landlord"))
				.andExpect(jsonPath("$.liftedAt").isNotEmpty());

		List<AuditLog> liftAudits = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.BLOCKLIST
						&& Long.valueOf(entryId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.BLOCKLIST_LIFT)
				.toList();
		assertThat(liftAudits).hasSize(1);

		// DENIED: editing or re-lifting a LIFTED entry
		mockMvc.perform(put("/api/blocklist/" + entryId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "09172223344",
								"reasonCategory", "OTHER",
								"reason", "Cannot edit lifted",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BLOCKLIST_NOT_ACTIVE"));

		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Lift again"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BLOCKLIST_NOT_ACTIVE"));

		// ALLOWED: same person CAN be added again after lift!
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "09172223344",
								"reasonCategory", "DISTURBANCE",
								"reason", "Repeat incident",
								"permanent", true
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("ACTIVE"));

		// AUTOMATIC EXPIRY: past-date ACTIVE entry auto-transitions to EXPIRED and cannot be edited or matched
		BlocklistEntry expiredEntry = new BlocklistEntry();
		expiredEntry.setFullName("Expired Person");
		expiredEntry.setNormalizedName(NameNormalizer.normalize("Expired Person"));
		expiredEntry.setContactNumber("09176667788");
		expiredEntry.setReasonCategory(BlocklistReasonCategory.OTHER);
		expiredEntry.setReason("Temporary ban");
		expiredEntry.setPermanent(false);
		expiredEntry.setExpiresAt(LocalDate.now(clock).minusDays(1));
		expiredEntry.setStatus(BlocklistStatus.ACTIVE);
		expiredEntry.setCreatedBy(landlordUser);
		expiredEntry = blocklistEntryRepository.save(expiredEntry);

		// Read-only GET endpoints report expired entry accurately without mutating on GET
		mockMvc.perform(get("/api/blocklist/" + expiredEntry.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("EXPIRED"));

		mockMvc.perform(get("/api/blocklist")
						.param("status", "EXPIRED")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + expiredEntry.getId() + ")].status").value("EXPIRED"));

		mockMvc.perform(get("/api/blocklist")
						.param("status", "ACTIVE")
						.param("search", "Expired Person")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		// Editing EXPIRED entry -> DENIED
		mockMvc.perform(put("/api/blocklist/" + expiredEntry.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Expired Person",
								"contactNumber", "09176667788",
								"reasonCategory", "OTHER",
								"reason", "Trying to edit expired",
								"permanent", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BLOCKLIST_NOT_ACTIVE"));

		// Expired entry does NOT block visitor check-in!
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Expired Person",
								"contactNumber", "09176667788",
								"purpose", "Delivery",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.matchType").value("NONE"));
	}

	@Test
	void visitorCheckIn_normalizationFakePhoneBlocklistAndOpenVisitRules() throws Exception {
		// Seed active blocklist entry
		MvcResult blRes = mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "+63 918-444-5566",
								"reasonCategory", "THEFT",
								"reason", "Stole packages",
								"permanent", true
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long blId = objectMapper.readTree(blRes.getResponse().getContentAsString()).get("id").asLong();

		// 1. DENIED (not saved): moved-out tenant
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Clean Visitor",
								"contactNumber", "09175551234",
								"purpose", "Visit",
								"tenantId", movedOutTenant.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));
		assertThat(visitorLogRepository.count()).isZero();

		// 1b. DENIED (not saved): invalid visitor name, symbol-only purpose, or missing physical ID verification
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "12345",
								"contactNumber", "09175551234",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_VISITOR_NAME"));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Clean Visitor",
								"contactNumber", "09175551234",
								"purpose", "...",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_PURPOSE"));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Clean Visitor",
								"purpose", "Family visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", false,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ID_VERIFICATION_REQUIRED"));
		assertThat(visitorLogRepository.count()).isZero();

		// 2. SAVED AS DENIED: invalid/fake phones (when optional phone is entered)
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Fake Phone Visitor",
								"contactNumber", "09111111111",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.matchType").value("INVALID_FAKE_PHONE"))
				.andExpect(jsonPath("$.visitorLog.status").value("DENIED"))
				.andExpect(jsonPath("$.matchedBlocklistEntry").value(nullValue()));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Bad Format Visitor",
								"contactNumber", "12345",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.matchType").value("INVALID_FAKE_PHONE"));

		// 3. SAVED AS DENIED: exact phone match on active blocklist (with different name and +63 format)
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Alias Name",
								"contactNumber", "+63 (918) 444-5566",
								"purpose", "Delivery",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.matchType").value("EXACT_PHONE"))
				.andExpect(jsonPath("$.message", containsString("José Dela Cruz Jr.")))
				.andExpect(jsonPath("$.visitorLog.status").value("DENIED"))
				.andExpect(jsonPath("$.matchedBlocklistEntry.id").value(blId))
				.andExpect(jsonPath("$.matchedBlocklistEntry.deniedAttemptsCount").value(1));

		// 4. SAVED AS DENIED: exact normalized name match with DIFFERENT valid phone ("Last, First III")
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Dela Cruz, Jose III",
								"contactNumber", "09179990011",
								"purpose", "Personal visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.matchType").value("EXACT_NAME"))
				.andExpect(jsonPath("$.visitorLog.status").value("DENIED"))
				.andExpect(jsonPath("$.matchedBlocklistEntry.id").value(blId))
				.andExpect(jsonPath("$.matchedBlocklistEntry.deniedAttemptsCount").value(2));

		// Verify deniedByName filter returns only the exact-name denied entry
		mockMvc.perform(get("/api/visitors")
						.param("deniedByName", "true")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].matchType").value("EXACT_NAME"));

		// Verify blocklist entry DTO reflects deniedAttemptsCount == 2
		mockMvc.perform(get("/api/blocklist/" + blId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deniedAttemptsCount").value(2));

		// 5. ALLOWED check-in with phone formatting normalization (+63 917-555-8192 -> 09175558192)
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Elena Gomez",
								"contactNumber", "+63 917-555-8192",
								"purpose", "Family visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.visitorLog.idVerified").value(true))
				.andExpect(jsonPath("$.visitorLog.contactNumber").value("09175558192"))
				.andExpect(jsonPath("$.visitorLog.roomNumberSnapshot").value("V101"))
				.andExpect(jsonPath("$.visitorLog.roomStatusSnapshot").value("OCCUPIED"));

		// 6. DENIED 409 (not saved): duplicate open visit with same normalized phone
		long countBeforeDup = visitorLogRepository.count();
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Elena Gomez",
								"contactNumber", "0917 555 8192",
								"purpose", "Second entry without timeout",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPEN_VISIT_EXISTS"));
		assertThat(visitorLogRepository.count()).isEqualTo(countBeforeDup);

		// 7. ALLOWED check-in WITHOUT optional contactNumber (ID verified), and duplicate open visit blocked by name
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "No Phone Visitor",
								"purpose", "Parcel drop-off",
								"tenantId", activeTenantB.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.visitorLog.idVerified").value(true))
				.andExpect(jsonPath("$.visitorLog.contactNumber").value(nullValue()));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "No Phone Visitor",
								"purpose", "Re-entry without timeout",
								"tenantId", activeTenantB.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPEN_VISIT_EXISTS"));
	}

	@Test
	void visitorCheckIn_nearMatchWarningsCancelVsProceed() throws Exception {
		// Seed active blocklist entry
		MvcResult blRes = mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Carlos Mendoza",
								"contactNumber", "09178889900",
								"reasonCategory", "DISTURBANCE",
								"reason", "Noise complaints",
								"permanent", true
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long blId = objectMapper.readTree(blRes.getResponse().getContentAsString()).get("id").asLong();

		// 1. Similar name (Levenshtein <= 2) without proceedDespiteWarning -> WARNING, NOT saved!
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Karlos Mendozza",
								"contactNumber", "09173331122",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true,
								"proceedDespiteWarning", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("WARNING"))
				.andExpect(jsonPath("$.matchType").value("SIMILAR_NAME"))
				.andExpect(jsonPath("$.visitorLog").value(nullValue()))
				.andExpect(jsonPath("$.matchedBlocklistEntry.id").value(blId));
		assertThat(visitorLogRepository.count()).isZero();

		// 2. Similar name (missing middle name match) -> WARNING, NOT saved
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Carlos Reyes Mendoza",
								"contactNumber", "09173331122",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("WARNING"))
				.andExpect(jsonPath("$.matchType").value("SIMILAR_NAME"))
				.andExpect(jsonPath("$.visitorLog").value(nullValue()));
		assertThat(visitorLogRepository.count()).isZero();

		// 3. Proceed despite similar name warning -> ALLOWED with warningAcknowledged=true
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Karlos Mendozza",
								"contactNumber", "09173331122",
								"purpose", "Verified different person",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true,
								"proceedDespiteWarning", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.matchType").value("SIMILAR_NAME"))
				.andExpect(jsonPath("$.visitorLog.status").value("ALLOWED"))
				.andExpect(jsonPath("$.visitorLog.warningAcknowledged").value(true))
				.andExpect(jsonPath("$.visitorLog.matchedBlocklistEntryId").value(blId))
				.andExpect(jsonPath("$.visitorLog.warningDetails").isNotEmpty());

		// 4. 1-digit phone diff warning -> cancel (not saved) then proceed (saved with warningAcknowledged=true)
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Ana Villanueva",
								"contactNumber", "09178889901",
								"purpose", "Study group",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true,
								"proceedDespiteWarning", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("WARNING"))
				.andExpect(jsonPath("$.matchType").value("SIMILAR_PHONE"))
				.andExpect(jsonPath("$.visitorLog").value(nullValue()));
		assertThat(visitorLogRepository.count()).isEqualTo(1);

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Ana Villanueva",
								"contactNumber", "09178889901",
								"purpose", "Study group",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true,
								"proceedDespiteWarning", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.matchType").value("SIMILAR_PHONE"))
				.andExpect(jsonPath("$.visitorLog.warningAcknowledged").value(true));
		assertThat(visitorLogRepository.count()).isEqualTo(2);
	}

	@Test
	void visitorTimeOutEditDeleteAndAuditRules() throws Exception {
		// Seed active blocklist entry for edit collision tests
		mockMvc.perform(post("/api/blocklist")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Banned Visitor",
								"contactNumber", "09176548210",
								"reasonCategory", "THEFT",
								"reason", "Banned",
								"permanent", true
						))))
				.andExpect(status().isCreated());

		// Check in an ALLOWED visitor and a DENIED visitor (fake phone)
		MvcResult allowedRes = mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode allowedLogJson = objectMapper.readTree(allowedRes.getResponse().getContentAsString()).get("visitorLog");
		long allowedId = allowedLogJson.get("id").asLong();
		// Shift timeIn 2 hours back so valid past time-out offsets (e.g., +30m, +45m) stay before nowPh
		VisitorLog allowedEntity = visitorLogRepository.findById(allowedId).orElseThrow();
		LocalDateTime storedTimeIn = allowedEntity.getTimeIn().minusHours(2);
		allowedEntity.setTimeIn(storedTimeIn);
		visitorLogRepository.saveAndFlush(allowedEntity);

		MvcResult deniedRes = mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Suspicious Guest",
								"contactNumber", "09000000000",
								"purpose", "Unknown",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", false
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andReturn();
		long deniedId = objectMapper.readTree(deniedRes.getResponse().getContentAsString())
				.get("visitorLog").get("id").asLong();

		// Time-out DENIED rules:
		// 1) Time-out on DENIED visitor -> 422
		mockMvc.perform(post("/api/visitors/" + deniedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_TIMEOUT_DENIED"));

		// 2) Time-out before timeIn -> 422; Time-out in the future -> 422
		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("timeOut", storedTimeIn.minusMinutes(5).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_TIME_OUT"));

		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("timeOut", LocalDateTime.now(clock).plusMinutes(15).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_TIME_OUT"));

		// 3) Valid dedicated time-out -> 200 OK (no VISITOR_EDIT audit)
		long visitorEditsBefore = auditLogRepository.findAll().stream()
				.filter(l -> l.getAction() == AuditAction.VISITOR_EDIT).count();

		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("timeOut", storedTimeIn.plusMinutes(30).toString()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.timeOut").isNotEmpty());

		assertThat(auditLogRepository.findAll().stream()
				.filter(l -> l.getAction() == AuditAction.VISITOR_EDIT).count()).isEqualTo(visitorEditsBefore);

		// 4) Duplicate time-out -> 409 ALREADY_TIMED_OUT
		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_TIMED_OUT"));

		// Edit DENIED rules:
		// 1) Cannot change DENIED -> ALLOWED
		Map<String, Object> allowDeniedBody = new LinkedHashMap<>();
		allowDeniedBody.put("visitorName", "Suspicious Guest");
		allowDeniedBody.put("contactNumber", "09172221100");
		allowDeniedBody.put("purpose", "Updated");
		allowDeniedBody.put("tenantId", activeTenantA.getId());
		allowDeniedBody.put("idVerified", true);
		allowDeniedBody.put("hostConfirmed", true);
		allowDeniedBody.put("status", "ALLOWED");

		mockMvc.perform(put("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(allowDeniedBody)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_ALLOW_DENIED_VISITOR"));

		// 2) Cannot set timeOut on DENIED record
		Map<String, Object> timeoutDeniedEdit = new LinkedHashMap<>();
		timeoutDeniedEdit.put("visitorName", "Suspicious Guest");
		timeoutDeniedEdit.put("contactNumber", "09000000000");
		timeoutDeniedEdit.put("purpose", "Unknown");
		timeoutDeniedEdit.put("tenantId", activeTenantA.getId());
		timeoutDeniedEdit.put("idVerified", true);
		timeoutDeniedEdit.put("hostConfirmed", false);
		timeoutDeniedEdit.put("timeOut", LocalDateTime.now(clock).plusMinutes(10).toString());

		mockMvc.perform(put("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(timeoutDeniedEdit)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_TIMEOUT_DENIED"));

		// 3) Cannot change timeIn
		Map<String, Object> changeTimeIn = new LinkedHashMap<>();
		changeTimeIn.put("visitorName", "Luis Manzano");
		changeTimeIn.put("contactNumber", "09172228899");
		changeTimeIn.put("purpose", "Drop off");
		changeTimeIn.put("tenantId", activeTenantA.getId());
		changeTimeIn.put("idVerified", true);
		changeTimeIn.put("hostConfirmed", true);
		changeTimeIn.put("timeIn", storedTimeIn.minusHours(2).toString());

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(changeTimeIn)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_CHANGE_TIME_IN"));

		// 4) Cannot edit name or phone to match active blocklist or fake phone
		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Banned Visitor",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BLOCKLIST_NAME_MATCH"));

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09176548210",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BLOCKLIST_PHONE_MATCH"));

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09123456789",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		// 5) Cannot change tenant to MOVED_OUT tenant
		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", movedOutTenant.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));

		// 6) Valid edit changing timeOut, tenant, name, phone -> writes VISITOR_EDIT AuditLog atomically
		Map<String, Object> validEdit = new LinkedHashMap<>();
		validEdit.put("visitorName", "Luis P. Manzano");
		validEdit.put("contactNumber", "+63 917-222-8800");
		validEdit.put("purpose", "Updated drop off");
		validEdit.put("tenantId", activeTenantB.getId());
		validEdit.put("idVerified", true);
		validEdit.put("hostConfirmed", true);
		validEdit.put("timeOut", storedTimeIn.plusMinutes(45).toString());

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(validEdit)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visitorName").value("Luis P. Manzano"))
				.andExpect(jsonPath("$.contactNumber").value("09172228800"))
				.andExpect(jsonPath("$.tenantId").value(activeTenantB.getId()))
				.andExpect(jsonPath("$.roomNumberSnapshot").value("V102"));

		List<AuditLog> visitorEdits = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.VISITOR
						&& Long.valueOf(allowedId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.VISITOR_EDIT)
				.toList();
		assertThat(visitorEdits).hasSize(1);
		assertThat(visitorEdits.get(0).getOldValues()).contains("Luis Manzano", "09172228899");
		assertThat(visitorEdits.get(0).getNewValues()).contains("Luis P. Manzano", "09172228800");

		// 7) Editing ONLY purpose & hostConfirmed still records VISITOR_EDIT AuditLog
		Map<String, Object> metadataOnlyEdit = new LinkedHashMap<>();
		metadataOnlyEdit.put("visitorName", "Luis P. Manzano");
		metadataOnlyEdit.put("contactNumber", "09172228800");
		metadataOnlyEdit.put("purpose", "Confirmed parcel pickup");
		metadataOnlyEdit.put("tenantId", activeTenantB.getId());
		metadataOnlyEdit.put("idVerified", true);
		metadataOnlyEdit.put("hostConfirmed", false);
		metadataOnlyEdit.put("timeOut", storedTimeIn.plusMinutes(45).toString());

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(metadataOnlyEdit)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.purpose").value("Confirmed parcel pickup"))
				.andExpect(jsonPath("$.hostConfirmed").value(false));

		List<AuditLog> visitorEditsAfterMetadata = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.VISITOR
						&& Long.valueOf(allowedId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.VISITOR_EDIT)
				.toList();
		assertThat(visitorEditsAfterMetadata).hasSize(2);

		// Delete rules:
		// 1) Caretaker gets 403 FORBIDDEN
		mockMvc.perform(delete("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// 2) Even Landlord CANNOT delete a DENIED visitor record!
		mockMvc.perform(delete("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DELETE_DENIED_VISITOR"));
		assertThat(visitorLogRepository.findById(deniedId)).isPresent();

		// 3) Landlord deleting ALLOWED visitor succeeds + writes VISITOR_DELETE AuditLog
		mockMvc.perform(delete("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());
		assertThat(visitorLogRepository.findById(allowedId)).isEmpty();

		List<AuditLog> deleteAudits = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.VISITOR
						&& Long.valueOf(allowedId).equals(l.getEntityId())
						&& l.getAction() == AuditAction.VISITOR_DELETE)
				.toList();
		assertThat(deleteAudits).hasSize(1);
		assertThat(deleteAudits.get(0).getOldValues()).contains("Luis P. Manzano");
	}

	@Test
	void visitorPrivacyMaskingSummaryPreviousDayFlagAndSuggest() throws Exception {
		// 1. Seed a previous-day open visit directly so flaggedPreviousDay and previousDayOpenCount are verified
		VisitorLog prevDayOpen = new VisitorLog();
		prevDayOpen.setVisitorName("Overnight Guest");
		prevDayOpen.setNormalizedName(NameNormalizer.normalize("Overnight Guest"));
		prevDayOpen.setContactNumber("09173824567");
		prevDayOpen.setPurpose("Forgot time out");
		prevDayOpen.setTenant(activeTenantA);
		prevDayOpen.setRoomNumberSnapshot("V101");
		prevDayOpen.setRoomStatusSnapshot(RoomStatus.OCCUPIED);
		prevDayOpen.setIdVerified(true);
		prevDayOpen.setHostConfirmed(true);
		prevDayOpen.setTimeIn(LocalDateTime.now(clock).minusDays(1).withHour(21).withMinute(0));
		prevDayOpen.setRecordedBy(landlordUser);
		prevDayOpen.setStatus(VisitorEntryStatus.ALLOWED);
		prevDayOpen.setMatchType(BlocklistMatchType.NONE);
		prevDayOpen = visitorLogRepository.save(prevDayOpen);

		// 2. Check in a today ALLOWED visitor
		MvcResult todayAllowedRes = mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Rafael Tan",
								"contactNumber", "09174827890",
								"purpose", "Lunch visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true,
								"hostConfirmed", true
						))))
				.andExpect(status().isOk())
				.andReturn();
		long todayAllowedId = objectMapper.readTree(todayAllowedRes.getResponse().getContentAsString())
				.get("visitorLog").get("id").asLong();

		// 3. Record 2 DENIED attempts for "Rafael Tan" (e.g. fake phone) so suggest returns previouslyDeniedCount == 2
		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/visitors/check-in")
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(Map.of(
									"visitorName", "Rafael Tan",
									"contactNumber", "09111111111",
									"purpose", "Attempt " + i,
									"tenantId", activeTenantA.getId(),
									"idVerified", true,
									"hostConfirmed", false
							))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.decision").value("DENIED"));
		}

		// CRITICAL PRIVACY RULE: List endpoint MUST mask phone number; Detail endpoint returns FULL unmasked phone
		mockMvc.perform(get("/api/visitors")
						.param("name", "Overnight Guest")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].contactNumber").value("0917 ••• 4567"))
				.andExpect(jsonPath("$.content[0].contactNumber", not(containsString("09173824567"))))
				.andExpect(jsonPath("$.content[0].flaggedPreviousDay").value(true))
				.andExpect(jsonPath("$.content[0].elapsedMinutes").isNumber());

		mockMvc.perform(get("/api/visitors/" + prevDayOpen.getId())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.contactNumber").value("09173824567"))
				.andExpect(jsonPath("$.maskedContactNumber").value("0917 ••• 4567"))
				.andExpect(jsonPath("$.flaggedPreviousDay").value(true));

		mockMvc.perform(get("/api/visitors/" + todayAllowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.contactNumber").value("09174827890"))
				.andExpect(jsonPath("$.flaggedPreviousDay").value(false));

		// Summary counts
		mockMvc.perform(get("/api/visitors/summary")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visitorsToday").value(1))
				.andExpect(jsonPath("$.deniedToday").value(2))
				.andExpect(jsonPath("$.currentlyInside").value(2))
				.andExpect(jsonPath("$.previousDayOpenCount").value(1));

		// Suggest autocomplete returns previouslyDeniedCount == 2 and maskedContactNumber
		mockMvc.perform(get("/api/visitors/suggest")
						.param("q", "Rafael")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].visitorName").value("Rafael Tan"))
				.andExpect(jsonPath("$[0].maskedContactNumber").isNotEmpty())
				.andExpect(jsonPath("$[0].lastVisitDate").isNotEmpty())
				.andExpect(jsonPath("$[0].previouslyDeniedCount").value(2));

		// Inverted date range on visitor log -> 422 INVALID_DATE_RANGE
		mockMvc.perform(get("/api/visitors")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
	}

	private Room findOrCreateRoom(String roomNumber, RoomType type, int capacity, BigDecimal monthlyRate) {
		Room room = roomRepository.findByNormalizedRoomNumber(roomNumber).orElseGet(Room::new);
		room.setRoomNumber(roomNumber);
		room.setNormalizedRoomNumber(roomNumber);
		room.setType(type);
		room.setCapacity(capacity);
		room.setMonthlyRate(monthlyRate);
		room.setStatus(RoomStatus.OCCUPIED);
		return roomRepository.save(room);
	}

	private Tenant findOrCreateTenant(String fullName, String phone, TenantStatus status, Room room) {
		Tenant t = tenantRepository.findAll().stream()
				.filter(existing -> phone.equals(existing.getContactNumber()))
				.findFirst()
				.orElseGet(Tenant::new);
		t.setFullName(fullName);
		t.setNormalizedName(NameNormalizer.normalize(fullName));
		t.setContactNumber(phone);
		t.setMoveInDate(LocalDate.now(clock).minusMonths(2));
		t.setMoveOutDate(status == TenantStatus.MOVED_OUT ? LocalDate.now(clock).minusDays(5) : null);
		t.setStatus(status);
		t.setRoom(room);
		return tenantRepository.save(t);
	}

	private String loginAndGetToken(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}
}
