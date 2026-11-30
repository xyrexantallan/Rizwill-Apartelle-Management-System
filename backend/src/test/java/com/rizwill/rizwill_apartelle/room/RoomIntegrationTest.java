package com.rizwill.rizwill_apartelle.room;

import java.math.BigDecimal;
import java.util.Map;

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
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.rizwill.rizwill_apartelle.Entity.Room;

@SpringBootTest
@ActiveProfiles("test")
class RoomIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";

	@Autowired
	private WebApplicationContext wac;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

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
	void roomCrudDuplicateNormalizationAndDeniedRules() throws Exception {
		// Create room -> starts AVAILABLE
		long roomId = createRoom("Room  RM-101", "SINGLE", 1, new BigDecimal("4500.00"), "Window facing garden");

		// Detail & list & all
		mockMvc.perform(get("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roomNumber").value("Room RM-101"))
				.andExpect(jsonPath("$.normalizedRoomNumber").value("RM-101"))
				.andExpect(jsonPath("$.status").value("AVAILABLE"))
				.andExpect(jsonPath("$.activeTenantCount").value(0));

		mockMvc.perform(get("/api/rooms")
						.param("search", "RM-101")
						.param("type", "SINGLE")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1));

		mockMvc.perform(get("/api/rooms/all")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk());

		// DENIED: duplicate roomNumber ignoring case, extra whitespace, and optional Room/Rm prefix
		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "  room    rm-101  ",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("5000.00")
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_ROOM_NUMBER"));

		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "RM-101",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("5000.00")
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_ROOM_NUMBER"));

		// DENIED: invalid characters in roomNumber, capacity > 20, monthlyRate > 500000
		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room @@@",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("4000.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ROOM_NUMBER"));

		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "---",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("4000.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ROOM_NUMBER"));

		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "RM-102-CapTooHigh",
								"type", "QUAD",
								"capacity", 25,
								"monthlyRate", new BigDecimal("4000.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_CAPACITY"));

		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "RM-102-RateTooHigh",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("600000.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MONTHLY_RATE"));

		// DENIED: non-positive capacity and rate
		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-102-BadCap",
								"type", "SINGLE",
								"capacity", 0,
								"monthlyRate", new BigDecimal("4000.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_CAPACITY"));

		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-102-BadRate",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("0.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_MONTHLY_RATE"));

		// DENIED: manually setting status to OCCUPIED
		mockMvc.perform(patch("/api/rooms/" + roomId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "OCCUPIED"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("MANUAL_OCCUPIED_NOT_ALLOWED"));

		// Allowed: mark empty room UNAVAILABLE then back to AVAILABLE
		mockMvc.perform(patch("/api/rooms/" + roomId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "UNAVAILABLE"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UNAVAILABLE"));

		mockMvc.perform(patch("/api/rooms/" + roomId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "AVAILABLE"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("AVAILABLE"));

		// DENIED: no DELETE endpoint on rooms
		mockMvc.perform(delete("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isMethodNotAllowed());
	}

	@Test
	void roomCapacityChangeRecalculatesOccupancyAndBlocksLoweringOrUnavailableWithTenants() throws Exception {
		long roomId = createRoom("Room RM-201", "DOUBLE", 2, new BigDecimal("6000.00"), null);

		// Add 2 active tenants -> room automatically becomes OCCUPIED
		createTenantInRoom("Ana Reyes", "09174520001", "2026-01-01", roomId);
		createTenantInRoom("Bea Santos", "09174520002", "2026-01-02", roomId);

		mockMvc.perform(get("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OCCUPIED"))
				.andExpect(jsonPath("$.activeTenantCount").value(2))
				.andExpect(jsonPath("$.occupants.length()").value(2));

		// DENIED: setting UNAVAILABLE while active tenants exist
		mockMvc.perform(patch("/api/rooms/" + roomId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "UNAVAILABLE"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("ROOM_HAS_ACTIVE_TENANTS"));

		// DENIED: lowering capacity below activeTenantCount (2 -> 1)
		mockMvc.perform(put("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-201",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("6500.00")
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CAPACITY_BELOW_OCCUPANTS"));

		// Increasing capacity (2 -> 3) automatically recalculates status OCCUPIED -> AVAILABLE!
		mockMvc.perform(put("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-201",
								"type", "QUAD",
								"capacity", 3,
								"monthlyRate", new BigDecimal("7500.00")
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("AVAILABLE"))
				.andExpect(jsonPath("$.capacity").value(3));

		// Lowering capacity back to 2 (equals activeTenantCount) automatically recalculates AVAILABLE -> OCCUPIED!
		mockMvc.perform(put("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-201",
								"type", "DOUBLE",
								"capacity", 2,
								"monthlyRate", new BigDecimal("6000.00")
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OCCUPIED"))
				.andExpect(jsonPath("$.capacity").value(2));
	}

	@Test
	void caretakerCannotCreateOrEditRoomsButCanToggleEmptyRoomStatus() throws Exception {
		long roomId = createRoom("Room RM-301", "SINGLE", 1, new BigDecimal("4200.00"), null);

		String caretakerEmail = "room.caretaker@test.local";
		String caretakerPass = "Care@1234!";
		User caretaker = userRepository.findByEmailIgnoreCase(caretakerEmail).orElseGet(() -> {
			User u = new User();
			u.setFullName("Room Caretaker");
			u.setEmail(caretakerEmail);
			u.setRole(Role.CARETAKER);
			u.setActive(true);
			u.setMustChangePassword(false);
			return u;
		});
		caretaker.setPasswordHash(passwordEncoder.encode(caretakerPass));
		caretaker.setActive(true);
		caretaker.setMustChangePassword(false);
		caretaker.setFailedLoginAttempts(0);
		caretaker.setLockedUntil(null);
		userRepository.save(caretaker);

		MvcResult loginRes = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"email", caretakerEmail,
								"password", caretakerPass
						))))
				.andExpect(status().isOk())
				.andReturn();
		String caretakerToken = objectMapper.readTree(loginRes.getResponse().getContentAsString()).get("token").asString();

		// CONTRACT 4: Caretaker cannot create or edit rooms (403 FORBIDDEN)
		mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-302",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("4200.00")
						))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		mockMvc.perform(put("/api/rooms/" + roomId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"roomNumber", "Room RM-301",
								"type", "SINGLE",
								"capacity", 1,
								"monthlyRate", new BigDecimal("4500.00")
						))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Operational status toggle remains accessible to Caretaker
		mockMvc.perform(patch("/api/rooms/" + roomId + "/status")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("status", "UNAVAILABLE"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UNAVAILABLE"));
	}

	private long createRoom(String roomNumber, String type, int capacity, BigDecimal rate, String notes) throws Exception {
		Map<String, Object> payload = notes != null
				? Map.of("roomNumber", roomNumber, "type", type, "capacity", capacity, "monthlyRate", rate, "notes", notes)
				: Map.of("roomNumber", roomNumber, "type", type, "capacity", capacity, "monthlyRate", rate);
		MvcResult res = mockMvc.perform(post("/api/rooms")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(payload)))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}

	private long createTenantInRoom(String fullName, String contact, String moveInDate, long roomId) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/tenants")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"fullName", fullName,
								"contactNumber", contact,
								"moveInDate", moveInDate,
								"roomId", roomId
						))))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}
}
