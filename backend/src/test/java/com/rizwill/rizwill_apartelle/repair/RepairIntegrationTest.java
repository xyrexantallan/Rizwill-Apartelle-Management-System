package com.rizwill.rizwill_apartelle.repair;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomType;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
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
import tools.jackson.databind.ObjectMapper;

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
	private AppProperties appProperties;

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

		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Test Landlord");
			u.setEmail(LANDLORD_EMAIL);
			u.setRole(Role.LANDLORD);
			return u;
		});
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		userRepository.save(landlord);

		User caretaker = userRepository.findByEmailIgnoreCase(CARETAKER_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Repair Caretaker");
			u.setEmail(CARETAKER_EMAIL);
			u.setRole(Role.CARETAKER);
			u.setActive(true);
			return u;
		});
		caretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		caretaker.setActive(true);
		userRepository.save(caretaker);

		landlordToken = loginAndGetToken(LANDLORD_EMAIL, LANDLORD_PASS);
		caretakerToken = loginAndGetToken(CARETAKER_EMAIL, CARETAKER_PASS);

		appProperties.getRepair().setAutoApproveLimit(new BigDecimal("500.00"));

		availableRoom = ensureRoom("REP-101", RoomStatus.AVAILABLE);
		occupiedRoom = ensureRoom("REP-102", RoomStatus.OCCUPIED);
		unavailableRoom = ensureRoom("REP-103", RoomStatus.UNAVAILABLE);
	}

	@AfterEach
	void tearDown() {
		repairRepository.deleteAll();
		appProperties.getRepair().setAutoApproveLimit(new BigDecimal("500.00"));
	}

	@Test
	void vacantAndUnavailableRoomsAllowedAndDynamicAutoApproveSettingFollowed() throws Exception {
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
				.andExpect(jsonPath("$.roomStatus").value("AVAILABLE"));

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
				.andExpect(jsonPath("$.roomStatus").value("UNAVAILABLE"));

		appProperties.getRepair().setAutoApproveLimit(new BigDecimal("1000.00"));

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
				.andExpect(jsonPath("$.status").value("APPROVED"));

		appProperties.getRepair().setAutoApproveLimit(new BigDecimal("300.00"));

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
				.andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));
	}

	@Test
	void duplicateOpenCategoryDeniedAcrossPendingApprovedInProgressAndAllowedAfterTerminal() throws Exception {
		long firstId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "PLUMBING",
				"Leaking pipe under sink", "HIGH", new BigDecimal("750.00"), null);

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

		createRepairAndGetId(caretakerToken, availableRoom.getId(), "ELECTRICAL",
				"Outlet loose", "LOW", new BigDecimal("250.00"), null);

		createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PLUMBING",
				"Shower head replacement", "LOW", new BigDecimal("350.00"), null);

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
	void editPendingReChecksLimitAndRejectStoresRemarks() throws Exception {
		long editId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "CARPENTRY",
				"Cabinet hinge repair", "MEDIUM", new BigDecimal("700.00"), null);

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
				.andExpect(jsonPath("$.status").value("APPROVED"));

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

		long rejectId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PAINTING_WALLS",
				"Repaint entire wall", "LOW", new BigDecimal("2500.00"), null);

		mockMvc.perform(post("/api/repairs/" + rejectId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Cost too high, repaint only damaged section"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"))
				.andExpect(jsonPath("$.remarks").value("Cost too high, repaint only damaged section"));

		createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "PAINTING_WALLS",
				"Touch-up damaged section only", "LOW", new BigDecimal("900.00"), null);
	}

	@Test
	void caretakerEditEnforcesOwnershipAndInvalidDateRangeReturns422() throws Exception {
		String otherCaretakerEmail = "repair.other.caretaker@test.local";
		User otherCaretaker = userRepository.findByEmailIgnoreCase(otherCaretakerEmail).orElseGet(() -> {
			User u = new User();
			u.setFullName("Other Repair Caretaker");
			u.setEmail(otherCaretakerEmail);
			u.setRole(Role.CARETAKER);
			u.setActive(true);
			return u;
		});
		otherCaretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		otherCaretaker.setActive(true);
		userRepository.save(otherCaretaker);
		String otherCaretakerToken = loginAndGetToken(otherCaretakerEmail, CARETAKER_PASS);

		long pendingId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "ELECTRICAL",
				"Breaker tripping repeatedly", "HIGH", new BigDecimal("900.00"), null);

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

		mockMvc.perform(get("/api/repairs")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
	}

	@Test
	void allDeniedRulesAndRbacEnforced() throws Exception {
		LocalDate today = LocalDate.now(clock);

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

		long pendingId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "PLUMBING",
				"Major pipe replacement", "URGENT", new BigDecimal("1000.00"), today.minusDays(3));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/repairs/" + pendingId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Not allowed"))))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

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

		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "09174528831"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 900.00, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_REPAIR_STATUS"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/approve")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("APPROVED"));

		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REPAIR_DELETE_NOT_ALLOWED"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 900.00, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent());

		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "09123456789"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_PHONE"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/dispatch")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("repairerName", "Mang Jose", "repairerContact", "0917-452-8831"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.repairerContact").value("09174528831"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 0, "resolvedDate", today.toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_ACTUAL_COST"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 950.00, "resolvedDate", today.minusDays(4).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_RESOLVED_DATE"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 950.00, "resolvedDate", today.plusDays(1).toString()))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_RESOLVED_DATE"));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 1200.01, "resolvedDate", today.toString()))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("COST_OVERRUN_LANDLORD_REQUIRED"))
				.andExpect(jsonPath("$.message").value(
						"Actual cost exceeds the estimate by more than 20%. Only the Landlord can complete this repair."));

		mockMvc.perform(post("/api/repairs/" + pendingId + "/complete")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("actualCost", 1350.00, "resolvedDate", today.toString(), "remarks", "Replaced main elbow"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DONE"))
				.andExpect(jsonPath("$.costVariance").value(350.00))
				.andExpect(jsonPath("$.costVariancePercent").value(35.00))
				.andExpect(jsonPath("$.remarks").value("Replaced main elbow"));

		mockMvc.perform(delete("/api/repairs/" + pendingId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent());

		long rejectedId = createRepairAndGetId(caretakerToken, unavailableRoom.getId(), "PEST_CONTROL",
				"Full fumigation", "MEDIUM", new BigDecimal("1800.00"), today);
		mockMvc.perform(post("/api/repairs/" + rejectedId + "/reject")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(json(Map.of("reason", "Schedule next quarter"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("REJECTED"))
				.andExpect(jsonPath("$.remarks").value("Schedule next quarter"));

		long deleteId = createRepairAndGetId(caretakerToken, unavailableRoom.getId(), "OTHER",
				"Duplicate accidental entry", "LOW", new BigDecimal("999.00"), today);
		mockMvc.perform(delete("/api/repairs/" + deleteId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());
	}

	@Test
	void urgentFirstPendingQueueAndMonthlyCostByResolvedDateAndSearchFilters() throws Exception {
		LocalDate today = LocalDate.now(clock);
		YearMonth currentMonth = YearMonth.from(today);
		YearMonth prevMonth = currentMonth.minusMonths(1);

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

		mockMvc.perform(get("/api/repairs/pending-approvals")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(5))
				.andExpect(jsonPath("$[0].id").value(urgentOlderId))
				.andExpect(jsonPath("$[1].id").value(urgentNewerId))
				.andExpect(jsonPath("$[2].id").value(highId))
				.andExpect(jsonPath("$[3].id").value(mediumId))
				.andExpect(jsonPath("$[4].id").value(lowOlderId));

		LocalDate prevMonthDate = prevMonth.atDay(15);
		long prevDoneId = createRepairAndGetId(caretakerToken, availableRoom.getId(), "APPLIANCE",
				"Previous month resolved repair", "LOW", new BigDecimal("400.00"), prevMonthDate.minusDays(2));
		dispatchAndComplete(prevDoneId, "09174528831", new BigDecimal("420.00"), prevMonthDate);

		long currDoneId = createRepairAndGetId(caretakerToken, occupiedRoom.getId(), "APPLIANCE",
				"Current month resolved repair", "MEDIUM", new BigDecimal("450.00"), prevMonthDate);
		dispatchAndComplete(currDoneId, "09184528831", new BigDecimal("480.00"), today);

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

		mockMvc.perform(get("/api/repairs/summary")
						.param("month", prevMonth.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.monthlyRepairCost").value(420.00));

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
		return roomRepository.findByRoomNumberIgnoreCase(roomNumber).map(r -> {
			r.setStatus(status);
			return roomRepository.save(r);
		}).orElseGet(() -> {
			Room r = new Room();
			r.setRoomNumber(roomNumber);
			r.setType(RoomType.SINGLE);
			r.setCapacity(2);
			r.setMonthlyRate(new BigDecimal("5000.00"));
			r.setStatus(status);
			return roomRepository.save(r);
		});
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
