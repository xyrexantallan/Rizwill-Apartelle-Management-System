package com.rizwill.rizwill_apartelle.repair;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;

@SpringBootTest
@ActiveProfiles("test")
class RepairIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";
	private static final String CARETAKER_EMAIL = "repair.caretaker@test.local";
	private static final String CARETAKER_PASS = "Care@1234!";

	@Autowired
	private WebApplicationContext wac;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private RepairRequestRepository repairRepository;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private Clock clock;

	private MockMvc mockMvc;
	private String landlordToken;
	private String caretakerToken;
	private Room availableRoom;
	private Room occupiedRoom;
	private Room unavailableRoom;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		repairRepository.deleteAll();

		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		landlord.setFailedLoginAttempts(0);
		landlord.setLockedUntil(null);
		userRepository.save(landlord);

		User caretaker = userRepository.findByEmailIgnoreCase(CARETAKER_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Repair Caretaker");
			u.setEmail(CARETAKER_EMAIL);
			u.setRole(Role.CARETAKER);
			u.setActive(true);
			u.setMustChangePassword(false);
			return u;
		});
		caretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		caretaker.setActive(true);
		caretaker.setFailedLoginAttempts(0);
		caretaker.setLockedUntil(null);
		userRepository.save(caretaker);

		landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		caretakerToken = loginAndGetToken(CARETAKER_EMAIL, CARETAKER_PASS);

		// Always ensure default ₱500.00 threshold before each test
		updateAutoApproveLimit("500.00");

		availableRoom = ensureRoom("REP-101", RoomStatus.AVAILABLE);
		occupiedRoom = ensureRoom("REP-102", RoomStatus.OCCUPIED);
		unavailableRoom = ensureRoom("REP-103", RoomStatus.UNAVAILABLE);
	}

	@AfterEach
	void tearDown() throws Exception {
		repairRepository.deleteAll();
		updateAutoApproveLimit("500.00");
	}

	@Test
	void vacantAndUnavailableRoomsAllowedAndDynamicAutoApproveSettingFollowed() throws Exception {
		// 1. Vacant (AVAILABLE) room with cost <= 500 -> auto-approved
		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "PLUMBING",
								"description", "Fix bathroom sink trap",
								"priority", "MEDIUM",
								"estimatedCost", 500.00
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.autoApproved").value(true))
				.andExpect(jsonPath("$.roomStatus").value("AVAILABLE"));

		// 2. UNAVAILABLE room with cost > 500 -> PENDING_APPROVAL
		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", unavailableRoom.getId(),
								"category", "ELECTRICAL",
								"description", "Rewire ceiling lights",
								"priority", "HIGH",
								"estimatedCost", 800.00
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
				.andExpect(jsonPath("$.autoApproved").value(false))
				.andExpect(jsonPath("$.roomStatus").value("UNAVAILABLE"));

		// 3. Landlord raises DB setting to ₱1,000.00 -> new ₱900.00 request auto-approves immediately!
		updateAutoApproveLimit("1000.00");

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", occupiedRoom.getId(),
								"category", "APPLIANCE",
								"description", "Replace exhaust fan",
								"priority", "LOW",
								"estimatedCost", 900.00
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.autoApproved").value(true));

		// 4. Lower DB setting to ₱300.00 -> ₱400.00 now requires approval!
		updateAutoApproveLimit("300.00");

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", occupiedRoom.getId(),
								"category", "LOCK_KEY",
								"description", "Replace doorknob",
								"priority", "HIGH",
								"estimatedCost", 400.00
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
				.andExpect(jsonPath("$.autoApproved").value(false));
	}

	@Test
	void duplicateOpenCategoryDeniedAcrossPendingApprovedInProgressAndAllowedAfterTerminal() throws Exception {
		// Create PENDING_APPROVAL PLUMBING repair on availableRoom
		long firstId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "PLUMBING",
				"Leaking pipe under sink", "HIGH", new BigDecimal("750.00"), null);

		// Duplicate while PENDING_APPROVAL -> 409 DENIED
		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "PLUMBING",
								"description", "Another plumbing request",
								"priority", "LOW",
								"estimatedCost", 300.00
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_OPEN_REPAIR"));

		// Different category on same room -> ALLOWED
		createRepairAndGetId(caretakerToken, availableRoom.getId(), "ELECTRICAL",
				"Outlet loose", "LOW", new BigDecimal("250.00"), null);

		// Same category on different room -> ALLOWED
		createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PLUMBING",
				"Shower head replacement", "LOW", new BigDecimal("350.00"), null);

		// Approve first -> still open -> duplicate STILL DENIED
		mockMvc.perform(post("/api/repairs/" + firstId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "PLUMBING",
								"description", "Duplicate while approved",
								"priority", "LOW",
								"estimatedCost", 200.00
						))))
				.andExpect(status().isConflict());

		// Dispatch first -> IN_PROGRESS -> still open -> duplicate STILL DENIED
		mockMvc.perform(post("/api/repairs/" + firstId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Kuya Mario", "repairerContact", "+63 917-452-8831"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.repairerContact").value("09174528831"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "PLUMBING",
								"description", "Duplicate while in progress",
								"priority", "LOW",
								"estimatedCost", 200.00
						))))
				.andExpect(status().isConflict());

		// Complete first -> DONE -> new PLUMBING repair on same room now ALLOWED!
		mockMvc.perform(post("/api/repairs/" + firstId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 780.00, "resolvedDate", LocalDate.now(clock).toString()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DONE"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "PLUMBING",
								"description", "New faucet handle",
								"priority", "LOW",
								"estimatedCost", 300.00
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("APPROVED"));
	}

	@Test
	void editPendingReChecksLimitAndResubmitPreservesHistoryAndChecksDuplicate() throws Exception {
		// Create pending repair (> 500)
		long editId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "CARPENTRY",
				"Cabinet hinge repair", "MEDIUM", new BigDecimal("700.00"), null);

		// Edit to <= 500 -> automatically transitions to APPROVED (autoApproved = true)
		mockMvc.perform(put("/api/repairs/" + editId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "CARPENTRY",
								"description", "Cabinet hinge repair - lower quote",
								"priority", "MEDIUM",
								"estimatedCost", 480.00
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.autoApproved").value(true));

		// Trying to edit an already APPROVED request -> DENIED 422
		mockMvc.perform(put("/api/repairs/" + editId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "CARPENTRY",
								"description", "Should fail",
								"priority", "LOW",
								"estimatedCost", 400.00
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		// Create another pending repair, reject it, then test resubmit duplicate check + history preservation
		long rejectId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PAINTING_WALLS",
				"Repaint entire wall", "LOW", new BigDecimal("2500.00"), null);

		mockMvc.perform(post("/api/repairs/" + rejectId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Cost too high, repaint only damaged section"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"))
				.andExpect(jsonPath("$.rejectionReason").value("Cost too high, repaint only damaged section"));

		// Create another open PAINTING_WALLS request in the same room (allowed because first is REJECTED)
		long competingId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PAINTING_WALLS",
				"Competing open painting job", "LOW", new BigDecimal("900.00"), null);

		// Resubmitting rejected request while competing open request exists -> DENIED 409
		mockMvc.perform(post("/api/repairs/" + rejectId + "/resubmit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"description", "Touch-up only",
								"estimatedCost", 450.00
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_OPEN_REPAIR"));

		// Delete the competing pending request so resubmit can proceed
		mockMvc.perform(delete("/api/repairs/" + competingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());

		// Resubmit even with estimatedCost <= 500 -> NEVER auto-approves, transitions to PENDING_APPROVAL, increments resubmissionCount, preserves rejection history!
		mockMvc.perform(post("/api/repairs/" + rejectId + "/resubmit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"description", "Touch-up damaged section only",
								"estimatedCost", 450.00
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
				.andExpect(jsonPath("$.autoApproved").value(false))
				.andExpect(jsonPath("$.resubmissionCount").value(1));

		// Landlord explicitly approves the resubmitted repair
		mockMvc.perform(post("/api/repairs/" + rejectId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"))
				.andExpect(jsonPath("$.autoApproved").value(false));

		// Verify GET detail returns full preserved history including prior REJECTED entry, RESUBMITTED, and APPROVED
		MvcResult detailRes = mockMvc.perform(get("/api/repairs/" + rejectId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode history = objectMapper.readTree(detailRes.getResponse().getContentAsString()).get("history");
		assertThat(history.size()).isGreaterThanOrEqualTo(4);
		assertThat(history.toString()).contains("Cost too high, repaint only damaged section");
		assertThat(history.toString()).contains("RESUBMITTED");
		assertThat(history.toString()).contains("APPROVED");
	}

	@Test
	void caretakerEditAndResubmitEnforceOwnershipAndInvalidDateRangeReturns422() throws Exception {
		String otherCaretakerEmail = "repair.other.caretaker@test.local";
		User otherCaretaker = userRepository.findByEmailIgnoreCase(otherCaretakerEmail).orElseGet(() -> {
			User u = new User();
			u.setFullName("Other Repair Caretaker");
			u.setEmail(otherCaretakerEmail);
			u.setRole(Role.CARETAKER);
			u.setActive(true);
			u.setMustChangePassword(false);
			return u;
		});
		otherCaretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		otherCaretaker.setActive(true);
		otherCaretaker.setFailedLoginAttempts(0);
		otherCaretaker.setLockedUntil(null);
		userRepository.save(otherCaretaker);
		String otherCaretakerToken = loginAndGetToken(otherCaretakerEmail, CARETAKER_PASS);

		long pendingId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "ELECTRICAL",
				"Breaker tripping repeatedly", "HIGH", new BigDecimal("900.00"), null);

		// Other caretaker CANNOT edit Caretaker A's pending repair -> 403 FORBIDDEN
		mockMvc.perform(put("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + otherCaretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "ELECTRICAL",
								"description", "Unauthorized edit attempt",
								"priority", "HIGH",
								"estimatedCost", 850.00
						))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Original caretaker CAN edit own pending repair -> 200 OK
		mockMvc.perform(put("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "ELECTRICAL",
								"description", "Breaker tripping on room circuit",
								"priority", "HIGH",
								"estimatedCost", 850.00
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.reportedById").isNumber());

		// Landlord rejects, then other caretaker CANNOT resubmit -> 403 FORBIDDEN
		mockMvc.perform(post("/api/repairs/" + pendingId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Need electrician quote first"))))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/repairs/" + pendingId + "/resubmit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + otherCaretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("description", "Unauthorized resubmit attempt", "estimatedCost", 750.00))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		// Landlord CAN resubmit any repair -> transitions to PENDING_APPROVAL (no auto-approve)
		mockMvc.perform(post("/api/repairs/" + pendingId + "/resubmit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("description", "With electrician quote", "estimatedCost", 350.00))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
				.andExpect(jsonPath("$.autoApproved").value(false));

		// Inverted date range on /api/repairs -> 422 INVALID_DATE_RANGE
		mockMvc.perform(get("/api/repairs")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
	}

	@Test
	void allDeniedRulesAndRbacAndAuditLogsEnforced() throws Exception {
		LocalDate today = LocalDate.now(clock);

		// DENIED Rule 2: Non-positive estimatedCost
		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "OTHER",
								"description", "Zero cost",
								"priority", "LOW",
								"estimatedCost", 0
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ESTIMATED_COST"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "OTHER",
								"description", "Negative cost",
								"priority", "LOW",
								"estimatedCost", -50
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ESTIMATED_COST"));

		// DENIED: short/numeric-only description, excessive cost, pre-2015 reportedDate, excessive auto-approve limit
		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "OTHER",
								"description", "12345",
								"priority", "LOW",
								"estimatedCost", 300
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DESCRIPTION"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "OTHER",
								"description", "Over max cost",
								"priority", "LOW",
								"estimatedCost", 1500000
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ESTIMATED_COST"));

		mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of(
								"roomId", availableRoom.getId(),
								"category", "OTHER",
								"description", "Pre-2015 reported date",
								"priority", "LOW",
								"estimatedCost", 300,
								"reportedDate", "2014-12-31"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPORTED_DATE"));

		mockMvc.perform(put("/api/settings/repair_auto_approve_limit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("settingValue", "2000000.00"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_SETTING_VALUE"));

		long pendingId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "PLUMBING",
				"Major pipe replacement", "URGENT", new BigDecimal("1000.00"), today.minusDays(3));

		// DENIED Rule 3: Caretaker cannot approve, reject, cancel, or delete (403)
		mockMvc.perform(post("/api/repairs/" + pendingId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/repairs/" + pendingId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Not allowed"))))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/repairs/" + pendingId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Not allowed"))))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

		// DENIED Rule 4: Rejecting without a reason or with too-short reason
		mockMvc.perform(post("/api/repairs/" + pendingId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "   "))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REJECTION_REASON_REQUIRED"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "no"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REJECTION_REASON_TOO_SHORT"));

		// DENIED Rule 6: Cancelling a PENDING_APPROVAL request
		mockMvc.perform(post("/api/repairs/" + pendingId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Trying to cancel pending"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		// DENIED Rule 7: Dispatching a PENDING_APPROVAL request
		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "09174528831"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		// DENIED Rule 8: Completing a PENDING_APPROVAL request
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 900.00, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		// Landlord approves -> writes AuditAction.REPAIR_APPROVE
		mockMvc.perform(post("/api/repairs/" + pendingId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"));

		// DENIED Rule 5: Even Landlord CANNOT delete an APPROVED request
		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REPAIR_DELETE_NOT_ALLOWED"));

		// DENIED Rule 4: Cancelling without a reason or with too-short reason
		mockMvc.perform(post("/api/repairs/" + pendingId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", ""))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANCEL_REASON_REQUIRED"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "..."))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANCEL_REASON_TOO_SHORT"));

		// DENIED Rule 8: Completing an APPROVED (not yet dispatched) request
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 900.00, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent());

		// Dispatch with fake PH phone -> DENIED 422
		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "09123456789"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		// Valid dispatch
		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "0917-452-8831"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.repairerContact").value("09174528831"));

		// DENIED Rule 2: Non-positive actualCost
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 0, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ACTUAL_COST"));

		// DENIED Rule 9: resolvedDate earlier than reportedDate
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 950.00, "resolvedDate", today.minusDays(4).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_RESOLVED_DATE"));

		// DENIED Rule 9: resolvedDate in the future
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 950.00, "resolvedDate", today.plusDays(1).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_RESOLVED_DATE"));

		// DENIED Rule 10: Caretaker completing when actualCost > estimatedCost * 1.20 (1200.01 > 1200.00)
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 1200.01, "resolvedDate", today.toString()))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("COST_OVERRUN_LANDLORD_REQUIRED"))
				.andExpect(jsonPath("$.message").value(
						"Actual cost exceeds the estimate by more than 20%. Only the Landlord can complete this repair."));

		// Landlord IS allowed to complete >20% overrun!
		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 1350.00, "resolvedDate", today.toString()))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DONE"))
				.andExpect(jsonPath("$.costVariance").value(350.00))
				.andExpect(jsonPath("$.costVariancePercent").value(35.00));

		// DENIED Rule 5 & 6 on DONE repair
		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent());
		mockMvc.perform(post("/api/repairs/" + pendingId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Too late"))))
				.andExpect(status().isUnprocessableContent());

		// Landlord cancels an APPROVED repair -> writes AuditAction.REPAIR_CANCEL
		long cancelId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "CLEANING",
				"Deep clean", "LOW", new BigDecimal("400.00"), today);
		mockMvc.perform(post("/api/repairs/" + cancelId + "/cancel")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Tenant cleaned room already"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancelReason").value("Tenant cleaned room already"));

		// Landlord rejects a pending repair -> writes AuditAction.REPAIR_REJECT
		long rejectedId = createRepairAndGetId(caretakerToken, unavailableRoom.getId(), "PEST_CONTROL",
				"Full fumigation", "MEDIUM", new BigDecimal("1800.00"), today);
		mockMvc.perform(post("/api/repairs/" + rejectedId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Schedule next quarter"))))
				.andExpect(status().isOk());

		// Landlord deletes a PENDING_APPROVAL repair -> writes AuditAction.REPAIR_DELETE
		long deleteId = createRepairAndGetId(caretakerToken, unavailableRoom.getId(), "OTHER",
				"Duplicate accidental entry", "LOW", new BigDecimal("999.00"), today);
		mockMvc.perform(delete("/api/repairs/" + deleteId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());

		// Verify all 4 AuditActions were recorded atomically in AuditLog!
		List<AuditLog> repairAudits = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.REPAIR)
				.toList();
		assertThat(repairAudits).extracting(AuditLog::getAction)
				.contains(
						AuditAction.REPAIR_APPROVE,
						AuditAction.REPAIR_REJECT,
						AuditAction.REPAIR_CANCEL,
						AuditAction.REPAIR_DELETE
				);
	}

	@Test
	void urgentFirstPendingQueueAndMonthlyCostByResolvedDateAndSearchFilters() throws Exception {
		LocalDate today = LocalDate.now(clock);
		YearMonth currentMonth = YearMonth.from(today);
		YearMonth prevMonth = currentMonth.minusMonths(1);

		// Create pending approvals out of priority/date order
		long lowOlderId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "CLEANING",
				"Low older task", "LOW", new BigDecimal("700.00"), today.minusDays(5));
		long highId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "ELECTRICAL",
				"High task", "HIGH", new BigDecimal("800.00"), today.minusDays(1));
		long urgentNewerId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PLUMBING",
				"Urgent newer task", "URGENT", new BigDecimal("900.00"), today);
		long urgentOlderId = createRepairAndGetId(caretakerToken, unavailableRoom.getId(), "LOCK_KEY",
				"Urgent older task", "URGENT", new BigDecimal("950.00"), today.minusDays(4));
		long mediumId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "CARPENTRY",
				"Medium task", "MEDIUM", new BigDecimal("600.00"), today.minusDays(2));

		// Pending approvals queue MUST return URGENT (oldest first) -> HIGH -> MEDIUM -> LOW
		mockMvc.perform(get("/api/repairs/pending-approvals")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(5))
				.andExpect(jsonPath("$[0].id").value(urgentOlderId))
				.andExpect(jsonPath("$[1].id").value(urgentNewerId))
				.andExpect(jsonPath("$[2].id").value(highId))
				.andExpect(jsonPath("$[3].id").value(mediumId))
				.andExpect(jsonPath("$[4].id").value(lowOlderId));

		// Create two completed repairs in different resolvedDate months
		LocalDate prevMonthDate = prevMonth.atDay(15);
		long prevDoneId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "APPLIANCE",
				"Previous month resolved repair", "LOW", new BigDecimal("400.00"), prevMonthDate.minusDays(2));
		dispatchAndComplete(prevDoneId, "09174528831", new BigDecimal("420.00"), prevMonthDate);

		long currDoneId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "APPLIANCE",
				"Current month resolved repair", "MEDIUM", new BigDecimal("450.00"), prevMonthDate);
		dispatchAndComplete(currDoneId, "09184528831", new BigDecimal("480.00"), today);

		// Summary for current month: counts ONLY currDoneId (480.00), NOT prevDoneId (420.00)!
		mockMvc.perform(get("/api/repairs/summary")
						.param("month", currentMonth.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.month").value(currentMonth.toString()))
				.andExpect(jsonPath("$.pendingApprovalsCount").value(5))
				.andExpect(jsonPath("$.openRequestsCount").value(5))
				.andExpect(jsonPath("$.urgentPendingCount").value(2))
				.andExpect(jsonPath("$.monthlyRepairCost").value(480.00))
				.andExpect(jsonPath("$.autoApproveLimit").value(500.00));

		// Summary for previous month: counts ONLY prevDoneId (420.00)
		mockMvc.perform(get("/api/repairs/summary")
						.param("month", prevMonth.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.monthlyRepairCost").value(420.00));

		// List filters: status + priority + roomId + search
		mockMvc.perform(get("/api/repairs")
						.param("status", "PENDING_APPROVAL")
						.param("priority", "URGENT")
						.param("search", "older")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(urgentOlderId));
	}

	private void dispatchAndComplete(long repairId, String phone, BigDecimal actualCost, LocalDate resolvedDate)
			throws Exception {
		mockMvc.perform(post("/api/repairs/" + repairId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Tech Danny", "repairerContact", phone))))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/repairs/" + repairId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", actualCost, "resolvedDate", resolvedDate.toString()))))
				.andExpect(status().isOk());
	}

	private long createRepairAndGetId(
			String token,
			Long roomId,
			String category,
			String description,
			String priority,
			BigDecimal estimatedCost,
			LocalDate reportedDate
	) throws Exception {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("roomId", roomId);
		body.put("category", category);
		body.put("description", description);
		body.put("priority", priority);
		body.put("estimatedCost", estimatedCost);
		if (reportedDate != null) {
			body.put("reportedDate", reportedDate.toString());
		}

		MvcResult res = mockMvc.perform(post("/api/repairs")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(body)))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}

	private Room ensureRoom(String roomNumber, RoomStatus status) {
		return roomRepository.findByNormalizedRoomNumber(roomNumber).map(r -> {
			r.setStatus(status);
			return roomRepository.save(r);
		}).orElseGet(() -> {
			Room r = new Room();
			r.setRoomNumber(roomNumber);
			r.setNormalizedRoomNumber(roomNumber);
			r.setType(RoomType.SINGLE);
			r.setCapacity(2);
			r.setMonthlyRate(new BigDecimal("5000.00"));
			r.setStatus(status);
			return roomRepository.save(r);
		});
	}

	private void updateAutoApproveLimit(String value) throws Exception {
		mockMvc.perform(put("/api/settings/repair_auto_approve_limit")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("settingValue", value))))
				.andExpect(status().isOk());
	}

	private String loginAndGetToken(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}

	private String json(Object value) {
		return objectMapper.writeValueAsString(value);
	}
}
