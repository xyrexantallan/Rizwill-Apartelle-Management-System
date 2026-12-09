package com.rizwill.rizwill_apartelle.visitor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Repository.BlocklistEntryRepository;
import com.rizwill.rizwill_apartelle.Enum.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Enum.BlocklistStatus;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Enum.TenantStatus;
import com.rizwill.rizwill_apartelle.Enum.Role;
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
import com.rizwill.rizwill_apartelle.Enum.VisitorEntryStatus;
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

		visitorLogRepository.deleteAll();
		blocklistEntryRepository.deleteAll();

		this.landlordUser = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Test Landlord");
			u.setEmail(LANDLORD_EMAIL);
			u.setRole(Role.LANDLORD);
			return u;
		});
		landlordUser.setFullName("Test Landlord");
		landlordUser.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlordUser.setActive(true);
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
				.andExpect(jsonPath("$.contactNumber").value("09172223344"))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.createdByName").value("Front Desk Caretaker"))
				.andReturn();
		long entryId = objectMapper.readTree(createRes.getResponse().getContentAsString()).get("id").asLong();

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

		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Trying to lift"))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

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

		mockMvc.perform(post("/api/blocklist/" + entryId + "/lift")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Settled dispute with landlord"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("LIFTED"))
				.andExpect(jsonPath("$.liftReason").value("Settled dispute with landlord"));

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

		BlocklistEntry expiredEntry = new BlocklistEntry();
		expiredEntry.setFullName("Expired Person");
		expiredEntry.setContactNumber("09176667788");
		expiredEntry.setReasonCategory(BlocklistReasonCategory.OTHER);
		expiredEntry.setReason("Temporary ban");
		expiredEntry.setExpiresAt(LocalDate.now(clock).minusDays(1));
		expiredEntry.setStatus(BlocklistStatus.ACTIVE);
		expiredEntry.setCreatedBy(landlordUser);
		expiredEntry = blocklistEntryRepository.save(expiredEntry);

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

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Expired Person",
								"contactNumber", "09176667788",
								"purpose", "Delivery",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"));
	}

	@Test
	void visitorCheckIn_normalizationFakePhoneBlocklistAndOpenVisitRules() throws Exception {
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

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Clean Visitor",
								"contactNumber", "09175551234",
								"purpose", "Visit",
								"tenantId", movedOutTenant.getId(),
								"idVerified", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));
		assertThat(visitorLogRepository.count()).isZero();

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "12345",
								"contactNumber", "09175551234",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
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
								"idVerified", true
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
								"idVerified", false
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ID_VERIFICATION_REQUIRED"));
		assertThat(visitorLogRepository.count()).isZero();

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Fake Phone Visitor",
								"contactNumber", "09111111111",
								"purpose", "Visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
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
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Alias Name",
								"contactNumber", "+63 (918) 444-5566",
								"purpose", "Delivery",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.message", containsString("José Dela Cruz Jr.")))
				.andExpect(jsonPath("$.visitorLog.status").value("DENIED"))
				.andExpect(jsonPath("$.matchedBlocklistEntry.id").value(blId))
				.andExpect(jsonPath("$.matchedBlocklistEntry.deniedAttemptsCount").value(1));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Dela Cruz, Jose III",
								"contactNumber", "09179990011",
								"purpose", "Personal visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andExpect(jsonPath("$.visitorLog.status").value("DENIED"))
				.andExpect(jsonPath("$.matchedBlocklistEntry.id").value(blId))
				.andExpect(jsonPath("$.matchedBlocklistEntry.deniedAttemptsCount").value(2));

		mockMvc.perform(get("/api/blocklist/" + blId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.deniedAttemptsCount").value(2));

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Elena Gomez",
								"contactNumber", "+63 917-555-8192",
								"purpose", "Family visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("ALLOWED"))
				.andExpect(jsonPath("$.visitorLog.idVerified").value(true))
				.andExpect(jsonPath("$.visitorLog.contactNumber").value("09175558192"))
				.andExpect(jsonPath("$.visitorLog.roomNumber").value("V101"));

		long countBeforeDup = visitorLogRepository.count();
		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Elena Gomez",
								"contactNumber", "0917 555 8192",
								"purpose", "Second entry without timeout",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPEN_VISIT_EXISTS"));
		assertThat(visitorLogRepository.count()).isEqualTo(countBeforeDup);

		mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "No Phone Visitor",
								"purpose", "Parcel drop-off",
								"tenantId", activeTenantB.getId(),
								"idVerified", true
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
								"idVerified", true
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("OPEN_VISIT_EXISTS"));
	}

	@Test
	void visitorTimeOutEditAndDeleteRules() throws Exception {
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

		MvcResult allowedRes = mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode allowedLogJson = objectMapper.readTree(allowedRes.getResponse().getContentAsString()).get("visitorLog");
		long allowedId = allowedLogJson.get("id").asLong();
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
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.decision").value("DENIED"))
				.andReturn();
		long deniedId = objectMapper.readTree(deniedRes.getResponse().getContentAsString())
				.get("visitorLog").get("id").asLong();

		mockMvc.perform(post("/api/visitors/" + deniedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_TIMEOUT_DENIED"));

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

		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("timeOut", storedTimeIn.plusMinutes(30).toString()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.timeOut").isNotEmpty());

		mockMvc.perform(post("/api/visitors/" + allowedId + "/time-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_TIMED_OUT"));

		Map<String, Object> allowDeniedBody = new LinkedHashMap<>();
		allowDeniedBody.put("visitorName", "Suspicious Guest");
		allowDeniedBody.put("contactNumber", "09172221100");
		allowDeniedBody.put("purpose", "Updated");
		allowDeniedBody.put("tenantId", activeTenantA.getId());
		allowDeniedBody.put("idVerified", true);
		allowDeniedBody.put("status", "ALLOWED");

		mockMvc.perform(put("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(allowDeniedBody)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_ALLOW_DENIED_VISITOR"));

		Map<String, Object> timeoutDeniedEdit = new LinkedHashMap<>();
		timeoutDeniedEdit.put("visitorName", "Suspicious Guest");
		timeoutDeniedEdit.put("contactNumber", "09000000000");
		timeoutDeniedEdit.put("purpose", "Unknown");
		timeoutDeniedEdit.put("tenantId", activeTenantA.getId());
		timeoutDeniedEdit.put("idVerified", true);
		timeoutDeniedEdit.put("timeOut", LocalDateTime.now(clock).plusMinutes(10).toString());

		mockMvc.perform(put("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(timeoutDeniedEdit)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_TIMEOUT_DENIED"));

		Map<String, Object> changeTimeIn = new LinkedHashMap<>();
		changeTimeIn.put("visitorName", "Luis Manzano");
		changeTimeIn.put("contactNumber", "09172228899");
		changeTimeIn.put("purpose", "Drop off");
		changeTimeIn.put("tenantId", activeTenantA.getId());
		changeTimeIn.put("idVerified", true);
		changeTimeIn.put("timeIn", storedTimeIn.minusHours(2).toString());

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(changeTimeIn)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_CHANGE_TIME_IN"));

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Banned Visitor",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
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
								"idVerified", true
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
								"idVerified", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Luis Manzano",
								"contactNumber", "09172228899",
								"purpose", "Drop off",
								"tenantId", movedOutTenant.getId(),
								"idVerified", true
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));

		Map<String, Object> validEdit = new LinkedHashMap<>();
		validEdit.put("visitorName", "Luis P. Manzano");
		validEdit.put("contactNumber", "+63 917-222-8800");
		validEdit.put("purpose", "Updated drop off");
		validEdit.put("tenantId", activeTenantB.getId());
		validEdit.put("idVerified", true);
		validEdit.put("timeOut", storedTimeIn.plusMinutes(45).toString());

		mockMvc.perform(put("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(validEdit)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visitorName").value("Luis P. Manzano"))
				.andExpect(jsonPath("$.contactNumber").value("09172228800"))
				.andExpect(jsonPath("$.tenantId").value(activeTenantB.getId()))
				.andExpect(jsonPath("$.roomNumber").value("V102"));

		mockMvc.perform(delete("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(delete("/api/visitors/" + deniedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DELETE_DENIED_VISITOR"));
		assertThat(visitorLogRepository.findById(deniedId)).isPresent();

		mockMvc.perform(delete("/api/visitors/" + allowedId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());
		assertThat(visitorLogRepository.findById(allowedId)).isEmpty();
	}

	@Test
	void visitorPrivacyMaskingSummaryPreviousDayFlagAndSuggest() throws Exception {
		VisitorLog prevDayOpen = new VisitorLog();
		prevDayOpen.setVisitorName("Overnight Guest");
		prevDayOpen.setContactNumber("09173824567");
		prevDayOpen.setPurpose("Forgot time out");
		prevDayOpen.setTenant(activeTenantA);
		prevDayOpen.setIdVerified(true);
		prevDayOpen.setTimeIn(LocalDateTime.now(clock).minusDays(1).withHour(21).withMinute(0));
		prevDayOpen.setRecordedBy(landlordUser);
		prevDayOpen.setStatus(VisitorEntryStatus.ALLOWED);
		prevDayOpen = visitorLogRepository.save(prevDayOpen);

		MvcResult todayAllowedRes = mockMvc.perform(post("/api/visitors/check-in")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"visitorName", "Rafael Tan",
								"contactNumber", "09174827890",
								"purpose", "Lunch visit",
								"tenantId", activeTenantA.getId(),
								"idVerified", true
						))))
				.andExpect(status().isOk())
				.andReturn();
		long todayAllowedId = objectMapper.readTree(todayAllowedRes.getResponse().getContentAsString())
				.get("visitorLog").get("id").asLong();

		for (int i = 0; i < 2; i++) {
			mockMvc.perform(post("/api/visitors/check-in")
							.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
							.contentType(MediaType.APPLICATION_JSON)
							.content(objectMapper.writeValueAsString(Map.of(
									"visitorName", "Rafael Tan",
									"contactNumber", "09111111111",
									"purpose", "Attempt " + i,
									"tenantId", activeTenantA.getId(),
									"idVerified", true
							))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.decision").value("DENIED"));
		}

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

		mockMvc.perform(get("/api/visitors/summary")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.visitorsToday").value(1))
				.andExpect(jsonPath("$.deniedToday").value(2))
				.andExpect(jsonPath("$.currentlyInside").value(2))
				.andExpect(jsonPath("$.previousDayOpenCount").value(1));

		mockMvc.perform(get("/api/visitors/suggest")
						.param("q", "Rafael")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].visitorName").value("Rafael Tan"))
				.andExpect(jsonPath("$[0].maskedContactNumber").isNotEmpty())
				.andExpect(jsonPath("$[0].lastVisitDate").isNotEmpty())
				.andExpect(jsonPath("$[0].previouslyDeniedCount").value(2));

		mockMvc.perform(get("/api/visitors")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
	}

	private Room findOrCreateRoom(String roomNumber, RoomType type, int capacity, BigDecimal monthlyRate) {
		Room room = roomRepository.findByRoomNumberIgnoreCase(roomNumber).orElseGet(Room::new);
		room.setRoomNumber(roomNumber);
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
