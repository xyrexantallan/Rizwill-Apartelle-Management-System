package com.rizwill.rizwill_apartelle.dashboard;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Repository.BlocklistEntryRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;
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

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DashboardIntegrationTest {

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
	private BillRepository billRepository;

	@Autowired
	private RepairRequestRepository repairRepository;

	@Autowired
	private BlocklistEntryRepository blocklistRepository;

	@Autowired
	private VisitorLogRepository visitorLogRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private Clock clock;

	private MockMvc mockMvc;
	private String token;
	private User landlord;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		this.landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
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
	void dashboardAggregatesRoomsIncomeOverdueRepairsAndVisitors() throws Exception {
		LocalDate today = LocalDate.now(clock);
		LocalDateTime now = LocalDateTime.now(clock);
		YearMonth ym = YearMonth.from(today);

		Room room = new Room();
		room.setRoomNumber("DASH-901");
		room.setNormalizedRoomNumber("DASH-901");
		room.setType(RoomType.SINGLE);
		room.setCapacity(1);
		room.setMonthlyRate(new BigDecimal("5500.00"));
		room.setStatus(RoomStatus.OCCUPIED);
		room = roomRepository.save(room);

		Tenant tenant = new Tenant();
		tenant.setFullName("Dashboard Tester");
		tenant.setNormalizedName("dashboard tester");
		tenant.setContactNumber("09179019011");
		tenant.setMoveInDate(today.minusMonths(2));
		tenant.setStatus(TenantStatus.ACTIVE);
		tenant.setRoom(room);
		tenant = tenantRepository.save(tenant);

		Bill overdueBill = new Bill();
		overdueBill.setTenant(tenant);
		overdueBill.setRoom(room);
		overdueBill.setBillingMonth(ym.minusMonths(1).toString());
		overdueBill.setRentAmount(new BigDecimal("5500.00"));
		overdueBill.setUtilitiesAmount(new BigDecimal("500.00"));
		overdueBill.setOtherChargesAmount(BigDecimal.ZERO.setScale(2));
		overdueBill.setTotalAmount(new BigDecimal("6000.00"));
		overdueBill.setPaidAmount(BigDecimal.ZERO.setScale(2));
		overdueBill.setBalanceAmount(new BigDecimal("6000.00"));
		overdueBill.setDueDate(today.minusDays(10));
		overdueBill.setStatus(BillStatus.UNPAID);
		overdueBill.setCreatedBy(landlord);
		billRepository.save(overdueBill);

		RepairRequest urgentRepair = new RepairRequest();
		urgentRepair.setRoom(room);
		urgentRepair.setCategory(RepairCategory.PLUMBING);
		urgentRepair.setDescription("Dashboard urgent pipe leak");
		urgentRepair.setPriority(RepairPriority.URGENT);
		urgentRepair.setEstimatedCost(new BigDecimal("1800.00"));
		urgentRepair.setStatus(RepairStatus.PENDING_APPROVAL);
		urgentRepair.setReportedDate(today);
		urgentRepair.setReportedBy(landlord);
		repairRepository.save(urgentRepair);

		BlocklistEntry blocked = new BlocklistEntry();
		blocked.setFullName("Dash Blocked Person");
		blocked.setNormalizedName(NameNormalizer.normalize("Dash Blocked Person"));
		blocked.setContactNumber("09179019099");
		blocked.setReasonCategory(BlocklistReasonCategory.THEFT);
		blocked.setReason("Dashboard test block");
		blocked.setPermanent(true);
		blocked.setStatus(BlocklistStatus.ACTIVE);
		blocked.setCreatedBy(landlord);
		blocked = blocklistRepository.save(blocked);

		VisitorLog inside = new VisitorLog();
		inside.setVisitorName("Dash Inside Guest");
		inside.setNormalizedName("dash inside guest");
		inside.setContactNumber("09179019022");
		inside.setPurpose("Delivery");
		inside.setTenant(tenant);
		inside.setRoomNumberSnapshot(room.getRoomNumber());
		inside.setRoomStatusSnapshot(room.getStatus());
		inside.setTimeIn(today.minusDays(1).atTime(20, 0));
		inside.setRecordedBy(landlord);
		inside.setStatus(VisitorEntryStatus.ALLOWED);
		inside.setMatchType(BlocklistMatchType.NONE);
		visitorLogRepository.save(inside);

		VisitorLog denied = new VisitorLog();
		denied.setVisitorName("Dash Blocked Person");
		denied.setNormalizedName("dash blocked person");
		denied.setContactNumber("09179019099");
		denied.setPurpose("Entry attempt");
		denied.setTenant(tenant);
		denied.setRoomNumberSnapshot(room.getRoomNumber());
		denied.setRoomStatusSnapshot(room.getStatus());
		denied.setTimeIn(now.minusMinutes(5).isBefore(today.atStartOfDay()) ? today.atStartOfDay().plusMinutes(1) : now.minusMinutes(5));
		denied.setRecordedBy(landlord);
		denied.setStatus(VisitorEntryStatus.DENIED);
		denied.setMatchType(BlocklistMatchType.EXACT_PHONE);
		denied.setMatchedBlocklistEntry(blocked);
		denied.setDenialReason("Matched blocklist.");
		visitorLogRepository.save(denied);

		mockMvc.perform(get("/api/dashboard")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.asOfDate").value(today.toString()))
				.andExpect(jsonPath("$.currentMonth").value(ym.toString()))
				.andExpect(jsonPath("$.totalRoomCount", greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.rooms[*].roomNumber", hasItem("DASH-901")))
				.andExpect(jsonPath("$.monthlyIncome.month").value(ym.toString()))
				.andExpect(jsonPath("$.overdueBillCount", greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.overdueBills[*].tenantName", hasItem("Dashboard Tester")))
				.andExpect(jsonPath("$.pendingApprovalsCount", greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.urgentPendingApprovalsCount", greaterThanOrEqualTo(1)))
				.andExpect(jsonPath("$.pendingRepairApprovals[*].description", hasItem("Dashboard urgent pipe leak")))
				.andExpect(jsonPath("$.visitorsCurrentlyInside[*].visitorName", hasItem("Dash Inside Guest")))
				.andExpect(jsonPath("$.visitorsCurrentlyInside[*].maskedContactNumber", hasItem("0917 ••• 9022")))
				.andExpect(jsonPath("$.deniedVisitorsToday[*].visitorName", hasItem("Dash Blocked Person")))
				.andExpect(jsonPath("$.deniedVisitorsToday[*].matchedBlocklistName", hasItem("Dash Blocked Person")));
	}
}
