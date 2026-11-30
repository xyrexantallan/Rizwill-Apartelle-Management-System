package com.rizwill.rizwill_apartelle.tenant;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Service.TenantUnpaidBalanceLookup.UnpaidBalanceSummary;
import com.rizwill.rizwill_apartelle.Dto.MoveOutPreviewResponse;
import com.rizwill.rizwill_apartelle.Dto.MoveOutRequest;
import com.rizwill.rizwill_apartelle.Dto.MoveOutResponse;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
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
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Service.TenantService;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Service.TenantUnpaidBalanceLookup;

@SpringBootTest
@ActiveProfiles("test")
class TenantIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";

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
	private PasswordEncoder passwordEncoder;

	@Autowired
	private Clock clock;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private MockMvc mockMvc;
	private String token;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		landlord.setFailedLoginAttempts(0);
		landlord.setLockedUntil(null);
		userRepository.save(landlord);

		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"email", LANDLORD_EMAIL,
								"password", LANDLORD_PASS
						))))
				.andExpect(status().isOk())
				.andReturn();
		this.token = objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}

	@Test
	void tenantValidationDuplicatePhoneAndNameDeniedRules() throws Exception {
		// Create active tenant with +63 format -> normalized to 09XXXXXXXXX
		MvcResult created = mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "+63 917-555-2341",
								"emergencyContactName", "Maria Dela Cruz",
								"emergencyContactNumber", "639185552342",
								"moveInDate", "2026-02-01"
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.normalizedName").value("jose dela cruz"))
				.andExpect(jsonPath("$.contactNumber").value("09175552341"))
				.andExpect(jsonPath("$.emergencyContactNumber").value("09185552342"))
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andReturn();
		long tenant1Id = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

		// DENIED: duplicate active tenant with same normalized name + contact
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Dela Cruz, Jose",
								"contactNumber", "09175552341",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_ACTIVE_TENANT"));

		// DENIED: invalid PH mobile number (contact)
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Invalid Phone Tenant",
								"contactNumber", "09123456789",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		// DENIED: single-word tenant name or digits in name
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Juan Jr.",
								"contactNumber", "09175552349",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_TENANT_NAME"));

		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Juan 12345",
								"contactNumber", "09175552349",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_TENANT_NAME"));

		// DENIED: incomplete emergency contact (phone without name, or name without phone)
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Incomplete Emergency Tenant",
								"contactNumber", "09175552349",
								"emergencyContactNumber", "09185552349",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INCOMPLETE_EMERGENCY_CONTACT"));

		// DENIED: invalid emergency contact name
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Bad Emergency Name",
								"contactNumber", "09175552349",
								"emergencyContactName", "12345",
								"emergencyContactNumber", "09185552349",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_EMERGENCY_CONTACT_NAME"));

		// DENIED: emergency contact matches tenant's own phone number
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Self Emergency Tenant",
								"contactNumber", "09175552349",
								"emergencyContactName", "Self Contact",
								"emergencyContactNumber", "+639175552349",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_EMERGENCY_CONTACT"));

		// DENIED: moveInDate > 1 year ahead or before 2015
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Future MoveIn Tenant",
								"contactNumber", "09175552349",
								"moveInDate", LocalDate.now(clock).plusYears(2).toString()
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MOVE_IN_DATE"));

		// DENIED: invalid PH mobile number (emergency contact)
		mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Bad Emergency Tenant",
								"contactNumber", "09175552349",
								"emergencyContactName", "Someone",
								"emergencyContactNumber", "12345",
								"moveInDate", "2026-02-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_PHONE"));

		// Create second tenant and verify update duplicate check ignores self but rejects clash with tenant1
		MvcResult created2 = mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Carlos Mendoza",
								"contactNumber", "09175558899",
								"moveInDate", "2026-02-02"
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long tenant2Id = objectMapper.readTree(created2.getResponse().getContentAsString()).get("id").asLong();

		// Updating tenant1 keeping same name+phone succeeds
		mockMvc.perform(put("/api/tenants/" + tenant1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "José Dela Cruz Jr.",
								"contactNumber", "09175552341",
								"emergencyContactName", "Updated Emergency",
								"emergencyContactNumber", "09185552342",
								"moveInDate", "2026-02-01"
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emergencyContactName").value("Updated Emergency"));

		// Updating tenant2 to clash with tenant1's normalized name + contact -> DENIED 409
		mockMvc.perform(put("/api/tenants/" + tenant2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", "Jose Dela Cruz",
								"contactNumber", "+639175552341",
								"moveInDate", "2026-02-02"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_ACTIVE_TENANT"));
	}

	@Test
	void assignTransferMoveOutTransitionsAndDeniedRules() throws Exception {
		long roomA = createRoom("Room T-301", "SINGLE", 1, new BigDecimal("5000.00"));
		long roomB = createRoom("Room T-302", "SINGLE", 1, new BigDecimal("5200.00"));
		long roomUnavailable = createRoom("Room T-303", "SINGLE", 1, new BigDecimal("4800.00"));

		mockMvc.perform(patch("/api/rooms/" + roomUnavailable + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "UNAVAILABLE"))))
				.andExpect(status().isOk());

		// Create unassigned tenant
		long tenantId = createUnassignedTenant("Elena Villanueva", "09176661001", "2026-03-01");

		// DENIED: assign to UNAVAILABLE room
		mockMvc.perform(post("/api/tenants/" + tenantId + "/assign-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("roomId", roomUnavailable))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ROOM_UNAVAILABLE"));

		// Assign to Room A (capacity 1) -> Room A becomes OCCUPIED
		mockMvc.perform(post("/api/tenants/" + tenantId + "/assign-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("roomId", roomA))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roomId").value(roomA))
				.andExpect(jsonPath("$.roomNumber").value("Room T-301"));

		mockMvc.perform(get("/api/rooms/" + roomA)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OCCUPIED"));

		// DENIED: assign another tenant to full Room A
		long otherTenantId = createUnassignedTenant("Diego Navarro", "09176661002", "2026-03-02");
		mockMvc.perform(post("/api/tenants/" + otherTenantId + "/assign-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("roomId", roomA))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ROOM_FULL"));

		// DENIED: transfer to same room
		mockMvc.perform(post("/api/tenants/" + tenantId + "/transfer-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("targetRoomId", roomA))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("SAME_ROOM_TRANSFER"));

		// Transfer from Room A -> Room B: Room A becomes AVAILABLE, Room B becomes OCCUPIED
		mockMvc.perform(post("/api/tenants/" + tenantId + "/transfer-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("targetRoomId", roomB))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roomId").value(roomB));

		mockMvc.perform(get("/api/rooms/" + roomA)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("AVAILABLE"))
				.andExpect(jsonPath("$.activeTenantCount").value(0));

		mockMvc.perform(get("/api/rooms/" + roomB)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OCCUPIED"))
				.andExpect(jsonPath("$.activeTenantCount").value(1));

		// Move-out preview works
		mockMvc.perform(get("/api/tenants/" + tenantId + "/move-out-preview")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unpaidBillCount").value(0));

		// DENIED: moveOutDate earlier than moveInDate or in the future
		mockMvc.perform(post("/api/tenants/" + tenantId + "/move-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("moveOutDate", "2026-02-28"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MOVE_OUT_DATE"));

		mockMvc.perform(post("/api/tenants/" + tenantId + "/move-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("moveOutDate", LocalDate.now(clock).plusDays(1).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MOVE_OUT_DATE"));

		// Valid move-out: keeps historical room on tenant, frees Room B -> AVAILABLE
		mockMvc.perform(post("/api/tenants/" + tenantId + "/move-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("moveOutDate", "2026-03-20"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tenant.status").value("MOVED_OUT"))
				.andExpect(jsonPath("$.tenant.moveOutDate").value("2026-03-20"))
				.andExpect(jsonPath("$.tenant.roomId").value(roomB));

		mockMvc.perform(get("/api/rooms/" + roomB)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("AVAILABLE"))
				.andExpect(jsonPath("$.activeTenantCount").value(0));

		// DENIED: moving out an already moved-out tenant
		mockMvc.perform(post("/api/tenants/" + tenantId + "/move-out")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("moveOutDate", "2026-03-25"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("ALREADY_MOVED_OUT"));

		// DENIED: assigning or transferring a MOVED_OUT tenant
		mockMvc.perform(post("/api/tenants/" + tenantId + "/assign-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("roomId", roomA))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));

		mockMvc.perform(post("/api/tenants/" + tenantId + "/transfer-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("targetRoomId", roomA))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_MOVED_OUT"));
	}

	@Test
	void moveOutNeverBlocksOnUnpaidBillsAndReturnsWarning() {
		Room room = new Room();
		room.setRoomNumber("Room T-401");
		room.setNormalizedRoomNumber("ROOM T-401");
		room.setType(RoomType.SINGLE);
		room.setCapacity(1);
		room.setMonthlyRate(new BigDecimal("5000.00"));
		room.setStatus(RoomStatus.OCCUPIED);
		room = roomRepository.save(room);

		Tenant tenant = new Tenant();
		tenant.setFullName("Paolo Bautista");
		tenant.setNormalizedName("paolo bautista");
		tenant.setContactNumber("09178884411");
		tenant.setMoveInDate(LocalDate.of(2026, 1, 15));
		tenant.setStatus(TenantStatus.ACTIVE);
		tenant.setRoom(room);
		tenant = tenantRepository.save(tenant);

		TenantUnpaidBalanceLookup stubLookup = tid -> new UnpaidBalanceSummary(2L, new BigDecimal("7250.50"));
		StaticListableBeanFactory beanFactory = new StaticListableBeanFactory(Map.of("stubLookup", stubLookup));
		ObjectProvider<TenantUnpaidBalanceLookup> provider = beanFactory.getBeanProvider(TenantUnpaidBalanceLookup.class);

		TenantService serviceWithUnpaid = new TenantService(tenantRepository, roomRepository, provider, clock);
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		Long tenantId = tenant.getId();

		MoveOutPreviewResponse preview = tx.execute(status -> serviceWithUnpaid.getMoveOutPreview(tenantId));
		assertThat(preview).isNotNull();
		assertThat(preview.unpaidBillCount()).isEqualTo(2L);
		assertThat(preview.unpaidBalance()).isEqualByComparingTo("7250.50");
		assertThat(preview.warning()).contains("2 unpaid bill(s)").contains("₱7,250.50");

		MoveOutResponse movedOut = tx.execute(status -> serviceWithUnpaid.moveOut(
				tenantId,
				new MoveOutRequest(LocalDate.of(2026, 4, 1))
		));
		assertThat(movedOut).isNotNull();
		assertThat(movedOut.tenant().status()).isEqualTo(TenantStatus.MOVED_OUT);
		assertThat(movedOut.tenant().roomId()).isEqualTo(room.getId());
		assertThat(movedOut.unpaidBillCount()).isEqualTo(2L);
		assertThat(movedOut.unpaidBalance()).isEqualByComparingTo("7250.50");
		assertThat(movedOut.warning()).contains("₱7,250.50");

		Room refreshedRoom = roomRepository.findById(room.getId()).orElseThrow();
		assertThat(refreshedRoom.getStatus()).isEqualTo(RoomStatus.AVAILABLE);
	}

	@Test
	void activeTenantsIncludesRoomAndSearchEscapesLikeWildcards() throws Exception {
		long roomId = createRoom("Room T-501", "SINGLE", 1, new BigDecimal("5100.00"));
		long tenantId = createUnassignedTenant("Nadia Flores", "09176665544", "2026-03-10");

		mockMvc.perform(post("/api/tenants/" + tenantId + "/assign-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("roomId", roomId))))
				.andExpect(status().isOk());

		// GET /api/tenants/active uses findByStatusWithRoom and returns room fields cleanly
		mockMvc.perform(get("/api/tenants/active")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.id == " + tenantId + ")].roomNumber").value("Room T-501"));

		// LIKE wildcards (% and _) are escaped in search queries
		mockMvc.perform(get("/api/tenants")
						.param("search", "%")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		mockMvc.perform(get("/api/tenants")
						.param("search", "_")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	private long createRoom(String roomNumber, String type, int capacity, BigDecimal rate) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", roomNumber,
								"type", type,
								"capacity", capacity,
								"monthlyRate", rate
						))))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}

	private long createUnassignedTenant(String fullName, String contact, String moveInDate) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", fullName,
								"contactNumber", contact,
								"moveInDate", moveInDate
						))))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}
}
