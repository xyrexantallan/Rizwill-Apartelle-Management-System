package com.rizwill.rizwill_apartelle.billing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;
import com.rizwill.rizwill_apartelle.Dto.MonthlyIncomeSummary;
import com.rizwill.rizwill_apartelle.Dto.TenantUnpaidSummary;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Service.TenantUnpaidBalanceLookup;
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
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Service.BillingSummaryService;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;

@SpringBootTest
@ActiveProfiles("test")
class BillingIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";
	private static final String CARETAKER_EMAIL = "billing.caretaker@test.local";
	private static final String CARETAKER_PASS = "Care@1234!";
	private static final AtomicInteger ROOM_SEQ = new AtomicInteger(100);
	private static final AtomicInteger TENANT_SEQ = new AtomicInteger(1);

	@Autowired
	private WebApplicationContext wac;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private Clock clock;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private RoomRepository roomRepository;

	@Autowired
	private TenantRepository tenantRepository;

	@Autowired
	private BillRepository billRepository;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private AuditLogRepository auditLogRepository;

	@Autowired
	private BillingSummaryService billingSummaryService;

	@Autowired
	private TenantUnpaidBalanceLookup unpaidBalanceLookup;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private MockMvc mockMvc;
	private String landlordToken;
	private String caretakerToken;
	private LocalDate todayPh;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();
		this.todayPh = LocalDate.now(clock);

		paymentRepository.deleteAll();
		billRepository.deleteAll();

		User landlord = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlord.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlord.setActive(true);
		landlord.setFailedLoginAttempts(0);
		landlord.setLockedUntil(null);
		userRepository.save(landlord);

		User caretaker = userRepository.findByEmailIgnoreCase(CARETAKER_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Billing Caretaker");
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
	}

	@Test
	void rentSuggestionSplitsEvenlyRoundsHalfUpAndEnforcesDeniedRules() throws Exception {
		// Exact split: 6000 / 2 = 3000.00
		Room room201 = saveRoom("201", RoomType.DOUBLE, 2, "6000.00", RoomStatus.OCCUPIED);
		Tenant t1 = saveTenant("Juan Dela Cruz", "09171000001", room201, TenantStatus.ACTIVE, todayPh.minusMonths(2), null);
		saveTenant("Pedro Santos", "09171000002", room201, TenantStatus.ACTIVE, todayPh.minusMonths(2), null);

		mockMvc.perform(get("/api/bills/suggest-rent")
						.param("tenantId", t1.getId().toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.roomId").value(room201.getId()))
				.andExpect(jsonPath("$.roomNumber").value(room201.getRoomNumber()))
				.andExpect(jsonPath("$.roomStatus").value("OCCUPIED"))
				.andExpect(jsonPath("$.roomMonthlyRate").value(6000.00))
				.andExpect(jsonPath("$.activeTenantCount").value(2))
				.andExpect(jsonPath("$.suggestedRent").value(3000.00))
				.andExpect(jsonPath("$.formula").value("₱6,000.00 ÷ 2 active tenants = ₱3,000.00"));

		// HALF_UP rounding: 10000 / 3 = 3333.33 and 5000 / 3 = 1666.67
		Room room301 = saveRoom("301", RoomType.QUAD, 4, "5000.00", RoomStatus.AVAILABLE);
		Tenant r1 = saveTenant("Ana Reyes", "09171000003", room301, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		saveTenant("Bela Cruz", "09171000004", room301, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		saveTenant("Cara Lim", "09171000005", room301, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		// Moved-out tenant in same room does NOT count as active!
		saveTenant("Old Tenant", "09171000006", room301, TenantStatus.MOVED_OUT, todayPh.minusMonths(3), todayPh.minusDays(5));

		mockMvc.perform(get("/api/bills/suggest-rent")
						.param("tenantId", r1.getId().toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.activeTenantCount").value(3))
				.andExpect(jsonPath("$.suggestedRent").value(1666.67))
				.andExpect(jsonPath("$.formula").value("₱5,000.00 ÷ 3 active tenants = ₱1,666.67"));

		// DENIED: tenant without a room
		Tenant noRoomTenant = saveTenant("Unassigned Tenant", "09171000007", null, TenantStatus.ACTIVE, todayPh, null);
		mockMvc.perform(get("/api/bills/suggest-rent")
						.param("tenantId", noRoomTenant.getId().toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_NO_ROOM"));

		// DENIED: room with 0 active tenants (e.g. moved-out tenant referencing historical room)
		Room emptyRoom = saveRoom("401", RoomType.SINGLE, 1, "4500.00", RoomStatus.AVAILABLE);
		Tenant movedOutOnly = saveTenant("Departed Tenant", "09171000008", emptyRoom, TenantStatus.MOVED_OUT, todayPh.minusMonths(2), todayPh.minusDays(1));
		mockMvc.perform(get("/api/bills/suggest-rent")
						.param("tenantId", movedOutOnly.getId().toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("NO_ACTIVE_TENANTS_IN_ROOM"));
	}

	@Test
	void billCreationDeniedRulesAndSnapshotImmutability() throws Exception {
		Room room = saveRoom("101", RoomType.SINGLE, 1, "5000.00", RoomStatus.OCCUPIED);
		Tenant activeTenant = saveTenant("Maria Clara", "09172000001", room, TenantStatus.ACTIVE, todayPh.minusMonths(3), null);
		Tenant noRoomTenant = saveTenant("No Room", "09172000002", null, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		YearMonth currentYm = YearMonth.from(todayPh);
		YearMonth lastYm = currentYm.minusMonths(1);
		Tenant movedOutTenant = saveTenant("Moved Out", "09172000003", room, TenantStatus.MOVED_OUT, todayPh.minusMonths(4), lastYm.atDay(15));

		// DENIED: tenant without room
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(noRoomTenant.getId(), currentYm.toString(), "5000", "500", "0", null, currentYm.atDay(5), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TENANT_NO_ROOM"));

		// DENIED: billing month AFTER move-out month
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(movedOutTenant.getId(), currentYm.toString(), "5000", "0", "0", null, currentYm.atDay(5), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_AFTER_MOVEOUT_MONTH"));

		// ALLOWED: billing month EQUAL TO move-out month
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(movedOutTenant.getId(), lastYm.toString(), "2500", "300", "0", null, lastYm.atDay(20), "Final month")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.totalAmount").value(2800.00))
				.andExpect(jsonPath("$.status").value("UNPAID"));

		// DENIED: billing month BEFORE move-in month (activeTenant moved in 3 months ago)
		YearMonth beforeMoveInYm = YearMonth.from(todayPh).minusMonths(4);
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), beforeMoveInYm.toString(), "5000", "0", "0", null, beforeMoveInYm.atDay(5), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_BEFORE_MOVEIN_MONTH"));

		// DENIED: dueDate earlier than first day of billingMonth
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000", "0", "0", null, currentYm.atDay(1).minusDays(1), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DUE_DATE"));

		// DENIED: dueDate more than 3 months after billingMonth
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000", "0", "0", null, currentYm.plusMonths(4).atDay(1), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DUE_DATE"));

		// DENIED: out-of-range billing month (before 2020)
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), "2019-12", "5000", "0", "0", null, LocalDate.of(2019, 12, 5), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_BILLING_MONTH"));

		// DENIED: negative component
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000", "-100", "0", null, currentYm.atDay(10), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("NEGATIVE_CHARGE"));

		// DENIED: monetary & meter rate upper bounds return 422 instead of DB overflow 409
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "100000000.00", "0", "0", null, currentYm.atDay(10), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("AMOUNT_TOO_LARGE"));

		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", activeTenant.getId(),
								"billingMonth", currentYm.toString(),
								"rentAmount", new BigDecimal("5000.00"),
								"electricityPrevReading", new BigDecimal("10.00"),
								"electricityCurrReading", new BigDecimal("20.00"),
								"electricityRate", new BigDecimal("10000.0000"),
								"dueDate", currentYm.atDay(10).toString()
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_METER_READING"));

		// DENIED: non-positive total
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "0", "0", "0", null, currentYm.atDay(10), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("NON_POSITIVE_BILL_TOTAL"));

		// DENIED: otherChargesAmount > 0 without description
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000", "0", "250", "   ", currentYm.atDay(10), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("OTHER_CHARGES_DESCRIPTION_REQUIRED"));

		// Valid bill creation by Caretaker
		MvcResult created = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000.00", "650.50", "150.00", "Key replacement", currentYm.atDay(10), "Monthly bill")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.totalAmount").value(5800.50))
				.andExpect(jsonPath("$.paidAmount").value(0.00))
				.andExpect(jsonPath("$.balanceAmount").value(5800.50))
				.andExpect(jsonPath("$.status").value("UNPAID"))
				.andReturn();
		long billId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

		// DENIED: duplicate non-voided bill for same tenant + billingMonth
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(activeTenant.getId(), currentYm.toString(), "5000", "0", "0", null, currentYm.atDay(15), null)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_BILL"));

		// Snapshot immutability: changing room.monthlyRate later MUST NOT change saved bill!
		room.setMonthlyRate(new BigDecimal("9999.00"));
		roomRepository.save(room);

		mockMvc.perform(get("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.rentAmount").value(5000.00))
				.andExpect(jsonPath("$.totalAmount").value(5800.50));
	}

	@Test
	void billEditVoidDeleteRulesRbacAndAuditLogs() throws Exception {
		Room room = saveRoom("102", RoomType.SINGLE, 1, "4000.00", RoomStatus.OCCUPIED);
		Tenant tenant = saveTenant("Jose Rizal", "09173000001", room, TenantStatus.ACTIVE, todayPh.minusMonths(2), null);
		YearMonth ym = YearMonth.from(todayPh);

		long billId = createBillViaApi(landlordToken, tenant.getId(), ym.toString(), "4000", "500", "0", null, ym.atDay(15));

		// Caretaker DENIED 403 on edit, void, delete
		mockMvc.perform(put("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateBillPayload("4200", "500", "0", null, ym.atDay(15), "Updated")))
				.andExpect(status().isForbidden());

		mockMvc.perform(post("/api/bills/" + billId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Wrong month"))))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

		// Record partial payment of 2000
		long paymentId = createPaymentViaApi(caretakerToken, billId, "2000.00", PaymentMethod.CASH, null, todayPh);

		// DENIED: deleting a PARTIAL bill with payments
		mockMvc.perform(delete("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DELETE_BILL"))
				.andExpect(jsonPath("$.message").value("Only unpaid bills with no payments can be deleted. Void this bill instead."));

		// DENIED: editing bill total below paidAmount (2000)
		mockMvc.perform(put("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateBillPayload("1500", "0", "0", null, ym.atDay(15), "Too low")))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("TOTAL_BELOW_PAID_AMOUNT"));

		// Landlord edits bill total down to exactly paidAmount (2000) -> status transitions to PAID + BILL_EDIT audit log!
		mockMvc.perform(put("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateBillPayload("1800", "200", "0", null, ym.atDay(20), "Discount applied")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(2000.00))
				.andExpect(jsonPath("$.paidAmount").value(2000.00))
				.andExpect(jsonPath("$.balanceAmount").value(0.00))
				.andExpect(jsonPath("$.status").value("PAID"));

		assertThat(auditLogRepository.findAll())
				.anyMatch(l -> l.getAction() == AuditAction.BILL_EDIT
						&& l.getEntityType() == AuditEntityType.BILL
						&& l.getEntityId().equals(billId)
						&& l.getOldValues().contains("4500.00")
						&& l.getNewValues().contains("2000.00"));

		// DENIED: void without reason
		mockMvc.perform(post("/api/bills/" + billId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "  "))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("VOID_REASON_REQUIRED"));

		// DENIED: void bill with payments without paymentHandlingNote
		mockMvc.perform(post("/api/bills/" + billId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Billed wrong room"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("VOID_PAYMENT_HANDLING_NOTE_REQUIRED"));

		// Void bill WITH reason + paymentHandlingNote -> preserves payment with onVoidedBill=true + BILL_VOID audit!
		mockMvc.perform(post("/api/bills/" + billId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"reason", "Duplicate charge error",
								"paymentHandlingNote", "Refunded ₱2,000.00 in cash to tenant"
						))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("VOIDED"))
				.andExpect(jsonPath("$.paidAmount").value(2000.00))
				.andExpect(jsonPath("$.voidReason").value("Duplicate charge error"))
				.andExpect(jsonPath("$.voidPaymentHandlingNote").value("Refunded ₱2,000.00 in cash to tenant"));

		// Preserved payment shows onVoidedBill = true in both detail and receipt!
		mockMvc.perform(get("/api/payments/" + paymentId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.onVoidedBill").value(true));

		mockMvc.perform(get("/api/payments/" + paymentId + "/receipt")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.onVoidedBill").value(true))
				.andExpect(jsonPath("$.billVoidReason").value("Duplicate charge error"));

		// DENIED: editing or deleting a payment that belongs to a VOIDED bill
		mockMvc.perform(put("/api/payments/" + paymentId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updatePaymentPayload("1500", PaymentMethod.CASH, null, todayPh, null, "Attempt edit on voided bill")))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_VOIDED"));

		mockMvc.perform(delete("/api/payments/" + paymentId)
						.param("reason", "Attempt delete on voided bill")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_VOIDED"));

		// DENIED: invalid date ranges on payments list & CSV export -> 422 INVALID_DATE_RANGE
		mockMvc.perform(get("/api/payments")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

		mockMvc.perform(get("/api/payments/export.csv")
						.param("dateFrom", "2026-12-10")
						.param("dateTo", "2026-12-01")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

		// LIKE wildcard characters (% and _) must be escaped rather than matching everything
		mockMvc.perform(get("/api/bills")
						.param("search", "%")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		// Separator-only reference/search filters must not match "%null%" across unrelated normalized references
		mockMvc.perform(get("/api/payments")
						.param("referenceNumber", "---")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		mockMvc.perform(get("/api/payments")
						.param("search", "---")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));

		// DENIED: editing a voided bill
		mockMvc.perform(put("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updateBillPayload("4000", "0", "0", null, ym.atDay(15), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_EDIT_VOIDED_BILL"));

		// DENIED: voiding an already-voided bill
		mockMvc.perform(post("/api/bills/" + billId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"reason", "Again",
								"paymentHandlingNote", "Again"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_ALREADY_VOIDED"));

		// DENIED: deleting a VOIDED bill
		mockMvc.perform(delete("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("CANNOT_DELETE_BILL"));

		// ALLOWED: creating a replacement bill for the SAME tenant + billingMonth after voiding!
		long replacementBillId = createBillViaApi(landlordToken, tenant.getId(), ym.toString(), "3800", "400", "0", null, ym.atDay(20));

		// Landlord CAN delete an UNPAID bill with zero payments + writes BILL_DELETE audit!
		mockMvc.perform(delete("/api/bills/" + replacementBillId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());

		assertThat(billRepository.findById(replacementBillId)).isEmpty();
		List<AuditLog> billLogs = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.BILL)
				.toList();
		assertThat(billLogs).extracting(AuditLog::getAction)
				.contains(AuditAction.BILL_EDIT, AuditAction.BILL_VOID, AuditAction.BILL_DELETE);
	}

	@Test
	void paymentDeniedRulesReferenceNormalizationEditDeleteAndAuditLogs() throws Exception {
		Room room = saveRoom("103", RoomType.SINGLE, 1, "5000.00", RoomStatus.OCCUPIED);
		Tenant tenant = saveTenant("Andres Bonifacio", "09174000001", room, TenantStatus.ACTIVE, todayPh.minusMonths(2), null);
		YearMonth ym = YearMonth.from(todayPh);

		long billId = createBillViaApi(landlordToken, tenant.getId(), ym.toString(), "5000", "0", "0", null, ym.atDay(25));

		// DENIED: amount <= 0
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "0", PaymentMethod.CASH, null, todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_PAYMENT_AMOUNT"));

		// DENIED: amount exceeds remaining balance
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "5000.01", PaymentMethod.CASH, null, todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));

		// DENIED: future paymentDate
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.CASH, null, todayPh.plusDays(1), null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FUTURE_PAYMENT_DATE"));

		// DENIED: GCASH missing reference number
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.GCASH, "   ", todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REFERENCE_NUMBER_REQUIRED"));

		// DENIED: BANK_TRANSFER missing reference number
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.BANK_TRANSFER, null, todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("REFERENCE_NUMBER_REQUIRED"));

		// DENIED: GCASH too short or missing digits
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.GCASH, "GC-9988", todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_GCASH_REFERENCE"));

		// DENIED: GCASH with obviously fake repeated/sequential digits
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.GCASH, "0000000000000", todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_REFERENCE_NUMBER"));

		// DENIED: BANK_TRANSFER too short / without digits / fake repeated pattern
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.BANK_TRANSFER, "BPI-ONLYTEXT", todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_BANK_REFERENCE"));

		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.BANK_TRANSFER, "BPI-000000", todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("FAKE_REFERENCE_NUMBER"));

		// Live verification endpoint checks format + unused status before recording
		mockMvc.perform(get("/api/payments/check-reference")
						.param("method", "GCASH")
						.param("referenceNumber", "1028 4931 0742 5")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valid").value(true))
				.andExpect(jsonPath("$.duplicate").value(false))
				.andExpect(jsonPath("$.normalizedReference").value("1028493107425"));

		// Valid GCASH payment (13 digits with spaces)
		long p1Id = createPaymentViaApi(caretakerToken, billId, "2000.00", PaymentMethod.GCASH, "1028 4931 0742 5", todayPh);

		// Live verification endpoint detects duplicate ignoring spaces & hyphens and returns conflicting receipt details
		mockMvc.perform(get("/api/payments/check-reference")
						.param("method", "BANK_TRANSFER")
						.param("referenceNumber", "1028-4931-0742-5")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valid").value(false))
				.andExpect(jsonPath("$.duplicate").value(true))
				.andExpect(jsonPath("$.code").value("DUPLICATE_REFERENCE_NUMBER"))
				.andExpect(jsonPath("$.conflictingPaymentId").value(p1Id))
				.andExpect(jsonPath("$.conflictingTenantName").value("Andres Bonifacio"))
				.andExpect(jsonPath("$.conflictingReceiptNumber").isNotEmpty());

		// Live verification ignores self when excludePaymentId is provided (for Edit modal)
		mockMvc.perform(get("/api/payments/check-reference")
						.param("method", "GCASH")
						.param("referenceNumber", "1028 4931 0742 5")
						.param("excludePaymentId", String.valueOf(p1Id))
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.valid").value(true))
				.andExpect(jsonPath("$.duplicate").value(false));

		// DENIED: duplicate reference number ignoring spaces & hyphens
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000", PaymentMethod.BANK_TRANSFER, "1028-4931-0742-5", todayPh, null)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("DUPLICATE_REFERENCE_NUMBER"));

		// CASH clears stale reference numbers cleanly & allows multiple CASH payments
		MvcResult cashWithStaleRef = mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "1000.00", PaymentMethod.CASH, "STALE-REF-SHOULD-CLEAR", todayPh, null)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.referenceNumber").isEmpty())
				.andReturn();
		long p2Id = objectMapper.readTree(cashWithStaleRef.getResponse().getContentAsString()).get("id").asLong();
		long p3Id = createPaymentViaApi(caretakerToken, billId, "2000.00", PaymentMethod.CASH, null, todayPh);

		// Bill is now PAID -> further payment DENIED!
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, "100", PaymentMethod.CASH, null, todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_ALREADY_PAID"));

		// Payment on VOIDED bill DENIED
		long voidTargetBillId = createBillViaApi(landlordToken, tenant.getId(), ym.minusMonths(1).toString(), "3000", "0", "0", null, ym.minusMonths(1).atDay(15));
		mockMvc.perform(post("/api/bills/" + voidTargetBillId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Test void"))))
				.andExpect(status().isOk());

		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(voidTargetBillId, "500", PaymentMethod.CASH, null, todayPh, null)))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("BILL_VOIDED"));

		// Caretaker DENIED 403 on edit & delete payment
		mockMvc.perform(put("/api/payments/" + p1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updatePaymentPayload("1500", PaymentMethod.GCASH, "1028 4931 0742 5", todayPh, null, "Fix")))
				.andExpect(status().isForbidden());

		mockMvc.perform(delete("/api/payments/" + p3Id)
						.param("reason", "Wrong entry")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isForbidden());

		// Landlord DENIED editing without reason
		mockMvc.perform(put("/api/payments/" + p1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updatePaymentPayload("1500", PaymentMethod.GCASH, "1028 4931 0742 5", todayPh, null, " ")))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("EDIT_REASON_REQUIRED"));

		// Landlord DENIED editing above bill.totalAmount - otherPaymentsSum (5000 - 3000 = 2000)
		mockMvc.perform(put("/api/payments/" + p1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updatePaymentPayload("2001", PaymentMethod.GCASH, "1028 4931 0742 5", todayPh, null, "Too high")))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));

		// Landlord edits p1 keeping SAME reference number (ignoring self) and reducing amount to 1500 -> bill becomes PARTIAL + PAYMENT_EDIT audit!
		mockMvc.perform(put("/api/payments/" + p1Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(updatePaymentPayload("1500", PaymentMethod.GCASH, "1028 4931 0742 5", todayPh, "Corrected", "Typo in original amount")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(1500.00))
				.andExpect(jsonPath("$.billStatus").value("PARTIAL"))
				.andExpect(jsonPath("$.billBalance").value(500.00));

		// Landlord DENIED deleting without reason or with > 1000-char reason param
		mockMvc.perform(delete("/api/payments/" + p2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("DELETE_REASON_REQUIRED"));

		mockMvc.perform(delete("/api/payments/" + p2Id)
						.param("reason", "x".repeat(1001))
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

		// Landlord deletes p2 via JSON body reason and p3 via query param reason -> bill recalculates to PARTIAL (1500 paid, 3500 balance)
		mockMvc.perform(delete("/api/payments/" + p2Id)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("reason", "Duplicate cash entry"))))
				.andExpect(status().isNoContent());

		mockMvc.perform(delete("/api/payments/" + p3Id)
						.param("reason", "Recorded on wrong bill")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());

		mockMvc.perform(get("/api/bills/" + billId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paidAmount").value(1500.00))
				.andExpect(jsonPath("$.balanceAmount").value(3500.00))
				.andExpect(jsonPath("$.status").value("PARTIAL"));

		List<AuditLog> paymentLogs = auditLogRepository.findAll().stream()
				.filter(l -> l.getEntityType() == AuditEntityType.PAYMENT)
				.toList();
		assertThat(paymentLogs).extracting(AuditLog::getAction)
				.contains(AuditAction.PAYMENT_EDIT, AuditAction.PAYMENT_DELETE);
	}

	@Test
	void overdueBillsGroupingSortingExclusionOfVoidedAndTenantStatementAndSummaries() throws Exception {
		Room roomA = saveRoom("201", RoomType.SINGLE, 1, "5000.00", RoomStatus.OCCUPIED);
		Room roomB = saveRoom("202", RoomType.SINGLE, 1, "4000.00", RoomStatus.OCCUPIED);
		Tenant tenantOldest = saveTenant("Oldest Debtor", "09175000001", roomA, TenantStatus.ACTIVE, todayPh.minusMonths(6), null);
		Tenant tenantNewer = saveTenant("Newer Debtor", "09175000002", roomB, TenantStatus.ACTIVE, todayPh.minusMonths(6), null);

		YearMonth ym2Ago = YearMonth.from(todayPh).minusMonths(2);
		YearMonth ym1Ago = YearMonth.from(todayPh).minusMonths(1);
		YearMonth ymNow = YearMonth.from(todayPh);

		// tenantOldest: 2 overdue bills (1 UNPAID from 2 months ago, 1 PARTIAL from 1 month ago), plus 1 VOIDED overdue bill (MUST be excluded!)
		long oldBill1 = createBillViaApi(landlordToken, tenantOldest.getId(), ym2Ago.toString(), "5000", "0", "0", null, ym2Ago.atDay(5));
		long oldBill2 = createBillViaApi(landlordToken, tenantOldest.getId(), ym1Ago.toString(), "5000", "500", "0", null, ym1Ago.atDay(5));
		createPaymentViaApi(landlordToken, oldBill2, "1500.00", PaymentMethod.CASH, null, todayPh);

		// Create & void a bill for tenantOldest in 3 months ago
		YearMonth ym3Ago = YearMonth.from(todayPh).minusMonths(3);
		long voidedBillId = createBillViaApi(landlordToken, tenantOldest.getId(), ym3Ago.toString(), "9000", "0", "0", null, ym3Ago.atDay(5));
		createPaymentViaApi(landlordToken, voidedBillId, "1000.00", PaymentMethod.CASH, null, todayPh);
		mockMvc.perform(post("/api/bills/" + voidedBillId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"reason", "Entered by mistake",
								"paymentHandlingNote", "Credited to next bill"
						))))
				.andExpect(status().isOk());

		// tenantNewer: 1 overdue bill (1 month ago) + 1 future-due bill (not overdue)
		createBillViaApi(landlordToken, tenantNewer.getId(), ym1Ago.toString(), "4000", "0", "0", null, ym1Ago.atDay(10));
		createBillViaApi(landlordToken, tenantNewer.getId(), ymNow.toString(), "4000", "0", "0", null, todayPh.plusDays(5));

		// Check GET /api/bills/overdue
		mockMvc.perform(get("/api/bills/overdue")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.overdueTenantCount").value(2))
				.andExpect(jsonPath("$.overdueBillCount").value(3))
				.andExpect(jsonPath("$.totalUnpaidAmount").value(13000.00))
				.andExpect(jsonPath("$.tenants[0].tenantId").value(tenantOldest.getId()))
				.andExpect(jsonPath("$.tenants[0].totalUnpaidAmount").value(9000.00))
				.andExpect(jsonPath("$.tenants[0].bills.length()").value(2))
				.andExpect(jsonPath("$.tenants[0].bills[0].id").value(oldBill1))
				.andExpect(jsonPath("$.tenants[0].bills[1].id").value(oldBill2))
				.andExpect(jsonPath("$.tenants[1].tenantId").value(tenantNewer.getId()))
				.andExpect(jsonPath("$.tenants[1].totalUnpaidAmount").value(4000.00));

		// Check GET /api/tenants/{tenantId}/statement
		mockMvc.perform(get("/api/tenants/" + tenantOldest.getId() + "/statement")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tenantId").value(tenantOldest.getId()))
				.andExpect(jsonPath("$.activeBills.length()").value(2))
				.andExpect(jsonPath("$.voidedBills.length()").value(1))
				.andExpect(jsonPath("$.payments.length()").value(2))
				.andExpect(jsonPath("$.totalBilled").value(10500.00))
				.andExpect(jsonPath("$.totalPaid").value(1500.00))
				.andExpect(jsonPath("$.totalPaidOnVoidedBills").value(1000.00))
				.andExpect(jsonPath("$.outstandingBalance").value(9000.00))
				.andExpect(jsonPath("$.unpaidBillCount").value(2))
				.andExpect(jsonPath("$.generatedAt").isNotEmpty());

		// Check BillingSummaryService + TenantUnpaidBalanceLookup (voided excluded!)
		TenantUnpaidSummary summary = billingSummaryService.getUnpaidSummaryForTenant(tenantOldest.getId());
		assertThat(summary.unpaidBillCount()).isEqualTo(2L);
		assertThat(summary.unpaidBalance()).isEqualByComparingTo("9000.00");

		TenantUnpaidBalanceLookup.UnpaidBalanceSummary lookup = unpaidBalanceLookup.getUnpaidSummary(tenantOldest.getId());
		assertThat(lookup.unpaidBillCount()).isEqualTo(2L);
		assertThat(lookup.unpaidBalance()).isEqualByComparingTo("9000.00");

		// Monthly income summary for ymNow: expected = 4000 (tenantNewer's non-voided ymNow bill), collected = 1500 (payment on non-voided oldBill2 made today; voided bill's 1000 payment excluded!)
		MonthlyIncomeSummary monthly = billingSummaryService.getMonthlyIncomeSummary(ymNow);
		assertThat(monthly.month()).isEqualTo(ymNow.toString());
		assertThat(monthly.expectedIncome()).isEqualByComparingTo("4000.00");
		assertThat(monthly.collectedIncome()).isEqualByComparingTo("1500.00");
	}

	@Test
	void concurrentPaymentsCannotOverpayRemainingBalance() throws Exception {
		Room room = saveRoom("501", RoomType.SINGLE, 1, "4000.00", RoomStatus.OCCUPIED);
		Tenant tenant = saveTenant("Concurrent Tenant", "09176000001", room, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		YearMonth ym = YearMonth.from(todayPh);

		// Scenario A: Bill of 4000; 2 simultaneous requests each trying to pay 3000 -> EXACTLY 1 succeeds, 1 denied!
		long billId = createBillViaApi(landlordToken, tenant.getId(), ym.toString(), "4000", "0", "0", null, ym.atDay(20));

		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch go = new CountDownLatch(1);
		try {
			List<Future<Integer>> futures = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				final String note = "Concurrent payment #" + i;
				futures.add(pool.submit(() -> {
					ready.countDown();
					go.await(5, TimeUnit.SECONDS);
					MvcResult res = mockMvc.perform(post("/api/payments")
									.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
									.contentType(MediaType.APPLICATION_JSON)
									.content(paymentPayload(billId, "3000.00", PaymentMethod.CASH, null, todayPh, note)))
							.andReturn();
					return res.getResponse().getStatus();
				}));
			}

			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			go.countDown();

			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> f : futures) {
				statuses.add(f.get(10, TimeUnit.SECONDS));
			}

			assertThat(statuses).containsExactlyInAnyOrder(201, 422);

			Bill updatedBill = billRepository.findById(billId).orElseThrow();
			assertThat(updatedBill.getPaidAmount()).isEqualByComparingTo("3000.00");
			assertThat(updatedBill.getBalanceAmount()).isEqualByComparingTo("1000.00");
			assertThat(updatedBill.getStatus()).isEqualTo(BillStatus.PARTIAL);
			assertThat(paymentRepository.countByBillId(billId)).isEqualTo(1L);

			// Scenario B: Another bill of 4000; 2 simultaneous requests of 2000 each -> BOTH succeed with distinct receipt numbers!
			long billId2 = createBillViaApi(landlordToken, tenant.getId(), ym.minusMonths(1).toString(), "4000", "0", "0", null, ym.minusMonths(1).atDay(20));
			CountDownLatch ready2 = new CountDownLatch(2);
			CountDownLatch go2 = new CountDownLatch(1);
			List<Future<Integer>> futures2 = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				final String note = "Split concurrent #" + i;
				futures2.add(pool.submit(() -> {
					ready2.countDown();
					go2.await(5, TimeUnit.SECONDS);
					MvcResult res = mockMvc.perform(post("/api/payments")
									.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
									.contentType(MediaType.APPLICATION_JSON)
									.content(paymentPayload(billId2, "2000.00", PaymentMethod.CASH, null, todayPh, note)))
							.andReturn();
					return res.getResponse().getStatus();
				}));
			}
			assertThat(ready2.await(5, TimeUnit.SECONDS)).isTrue();
			go2.countDown();

			List<Integer> statuses2 = new ArrayList<>();
			for (Future<Integer> f : futures2) {
				statuses2.add(f.get(10, TimeUnit.SECONDS));
			}
			assertThat(statuses2).containsExactly(201, 201);

			Bill fullyPaid = billRepository.findById(billId2).orElseThrow();
			assertThat(fullyPaid.getPaidAmount()).isEqualByComparingTo("4000.00");
			assertThat(fullyPaid.getBalanceAmount()).isEqualByComparingTo("0.00");
			assertThat(fullyPaid.getStatus()).isEqualTo(BillStatus.PAID);
			List<Payment> splitPayments = paymentRepository.findByBillIdWithDetails(billId2);
			assertThat(splitPayments).hasSize(2);
			assertThat(splitPayments.get(0).getReceiptNumber()).isNotEqualTo(splitPayments.get(1).getReceiptNumber());
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	void billAndAuditLogRollBackAtomicallyOnTransactionFailure() throws Exception {
		Room room = saveRoom("601", RoomType.SINGLE, 1, "3500.00", RoomStatus.OCCUPIED);
		Tenant tenant = saveTenant("Atomic Tenant", "09177000001", room, TenantStatus.ACTIVE, todayPh.minusMonths(1), null);
		YearMonth ym = YearMonth.from(todayPh);

		long billId = createBillViaApi(landlordToken, tenant.getId(), ym.toString(), "3500", "0", "0", null, ym.atDay(15));
		long auditCountBefore = auditLogRepository.count();

		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		try {
			tx.executeWithoutResult(status -> {
				Bill b = billRepository.findByIdForUpdate(billId).orElseThrow();
				b.setStatus(BillStatus.VOIDED);
				billRepository.save(b);
				throw new IllegalStateException("Simulated rollback");
			});
		} catch (IllegalStateException expected) {
			// expected
		}

		assertThat(billRepository.findById(billId).orElseThrow().getStatus()).isEqualTo(BillStatus.UNPAID);
		assertThat(auditLogRepository.count()).isEqualTo(auditCountBefore);
	}

	private Room saveRoom(String roomLabel, RoomType type, int capacity, String rate, RoomStatus status) {
		String uniqueNumber = "B" + ROOM_SEQ.incrementAndGet() + "-" + roomLabel;
		Room room = new Room();
		room.setRoomNumber(uniqueNumber);
		room.setNormalizedRoomNumber(uniqueNumber.trim().toUpperCase());
		room.setType(type);
		room.setCapacity(capacity);
		room.setMonthlyRate(new BigDecimal(rate));
		room.setStatus(status);
		return roomRepository.save(room);
	}

	private Tenant saveTenant(
			String fullName,
			String contactNumber,
			Room room,
			TenantStatus status,
			LocalDate moveInDate,
			LocalDate moveOutDate
	) {
		Tenant tenant = new Tenant();
		tenant.setFullName(fullName);
		tenant.setNormalizedName(fullName.toLowerCase());
		tenant.setContactNumber("09178" + String.format("%06d", TENANT_SEQ.incrementAndGet()));
		tenant.setMoveInDate(moveInDate);
		tenant.setMoveOutDate(moveOutDate);
		tenant.setStatus(status);
		tenant.setRoom(room);
		return tenantRepository.save(tenant);
	}

	private String loginAndGetToken(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}

	private long createBillViaApi(
			String token,
			Long tenantId,
			String billingMonth,
			String rent,
			String utilities,
			String other,
			String otherDesc,
			LocalDate dueDate
	) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(billPayload(tenantId, billingMonth, rent, utilities, other, otherDesc, dueDate, null)))
				.andExpect(status().isCreated())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
	}

	private long createPaymentViaApi(
			String token,
			Long billId,
			String amount,
			PaymentMethod method,
			String referenceNumber,
			LocalDate paymentDate
	) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
						.contentType(MediaType.APPLICATION_JSON)
						.content(paymentPayload(billId, amount, method, referenceNumber, paymentDate, null)))
				.andExpect(status().isCreated())
				.andReturn();
		JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
		assertThat(node.get("receiptNumber").asString()).startsWith("OR-");
		return node.get("id").asLong();
	}

	private String billPayload(
			Long tenantId,
			String billingMonth,
			String rent,
			String utilities,
			String other,
			String otherDesc,
			LocalDate dueDate,
			String notes
	) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("tenantId", tenantId);
		body.put("billingMonth", billingMonth);
		body.put("rentAmount", new BigDecimal(rent));
		body.put("utilitiesAmount", new BigDecimal(utilities));
		body.put("otherChargesAmount", new BigDecimal(other));
		if (otherDesc != null) {
			body.put("otherChargesDescription", otherDesc);
		}
		body.put("dueDate", dueDate.toString());
		if (notes != null) {
			body.put("notes", notes);
		}
		return objectMapper.writeValueAsString(body);
	}

	private String updateBillPayload(
			String rent,
			String utilities,
			String other,
			String otherDesc,
			LocalDate dueDate,
			String notes
	) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("rentAmount", new BigDecimal(rent));
		body.put("utilitiesAmount", new BigDecimal(utilities));
		body.put("otherChargesAmount", new BigDecimal(other));
		if (otherDesc != null) {
			body.put("otherChargesDescription", otherDesc);
		}
		body.put("dueDate", dueDate.toString());
		if (notes != null) {
			body.put("notes", notes);
		}
		return objectMapper.writeValueAsString(body);
	}

	private String paymentPayload(
			Long billId,
			String amount,
			PaymentMethod method,
			String referenceNumber,
			LocalDate paymentDate,
			String notes
	) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("billId", billId);
		body.put("amount", new BigDecimal(amount));
		body.put("method", method.name());
		if (referenceNumber != null) {
			body.put("referenceNumber", referenceNumber);
		}
		body.put("paymentDate", paymentDate.toString());
		if (notes != null) {
			body.put("notes", notes);
		}
		return objectMapper.writeValueAsString(body);
	}

	private String updatePaymentPayload(
			String amount,
			PaymentMethod method,
			String referenceNumber,
			LocalDate paymentDate,
			String notes,
			String reason
	) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("amount", new BigDecimal(amount));
		body.put("method", method.name());
		if (referenceNumber != null) {
			body.put("referenceNumber", referenceNumber);
		}
		body.put("paymentDate", paymentDate.toString());
		if (notes != null) {
			body.put("notes", notes);
		}
		body.put("reason", reason);
		return objectMapper.writeValueAsString(body);
	}
}
