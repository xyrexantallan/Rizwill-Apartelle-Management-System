package com.rizwill.rizwill_apartelle.billing;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.rizwill.rizwill_apartelle.Common.CsvUtils;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentIdempotencyKeyRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
import com.rizwill.rizwill_apartelle.Repository.ReceiptSequenceRepository;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class BillingUpgradesIntegrationTest {

	private static final String LANDLORD_EMAIL = "landlord@test.local";
	private static final String LANDLORD_PASS = "Landlord@123!";
	private static final String CARETAKER_EMAIL = "billing.upg.caretaker@test.local";
	private static final String CARETAKER_PASS = "Care@1234!";
	private static final AtomicInteger SEQ = new AtomicInteger(700);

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
	private PaymentIdempotencyKeyRepository paymentIdempotencyKeyRepository;

	@Autowired
	private ReceiptSequenceRepository receiptSequenceRepository;

	private MockMvc mockMvc;
	private String landlordToken;
	private String caretakerToken;
	private User landlordUser;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		this.landlordUser = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseThrow();
		landlordUser.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlordUser.setActive(true);
		landlordUser.setFailedLoginAttempts(0);
		landlordUser.setLockedUntil(null);
		userRepository.save(landlordUser);

		User caretaker = userRepository.findByEmailIgnoreCase(CARETAKER_EMAIL).orElseGet(() -> {
			User c = new User();
			c.setFullName("Upgrade Caretaker");
			c.setEmail(CARETAKER_EMAIL);
			c.setRole(Role.CARETAKER);
			return c;
		});
		caretaker.setPasswordHash(passwordEncoder.encode(CARETAKER_PASS));
		caretaker.setActive(true);
		caretaker.setFailedLoginAttempts(0);
		caretaker.setLockedUntil(null);
		userRepository.save(caretaker);

		this.landlordToken = login(LANDLORD_EMAIL, LANDLORD_PASS);
		this.caretakerToken = login(CARETAKER_EMAIL, CARETAKER_PASS);
	}

	@Test
	void electricityAndWaterMeterReadingsComputeUtilitiesAndRejectReversedMeters() throws Exception {
		Room room = createRoom("UPG-M1", 1, new BigDecimal("5000.00"));
		Tenant tenant = createTenant("Meter Reading Tenant", room);
		String month = "2026-07";

		// DENIED: current electricity reading < previous reading
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", tenant.getId(),
								"billingMonth", month,
								"rentAmount", new BigDecimal("5000.00"),
								"electricityPrevReading", new BigDecimal("200.00"),
								"electricityCurrReading", new BigDecimal("180.00"),
								"electricityRate", new BigDecimal("12.50"),
								"dueDate", "2026-07-05"
						))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("INVALID_METER_READING"));

		// Valid meter readings: 142 -> 178 kWh * 12.50 = 450.00; water 10 -> 14 m3 * 50.00 = 200.00 -> utilities = 650.00
		MvcResult created = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.ofEntries(
								Map.entry("tenantId", tenant.getId()),
								Map.entry("billingMonth", month),
								Map.entry("rentAmount", new BigDecimal("5000.00")),
								Map.entry("electricityPrevReading", new BigDecimal("142.00")),
								Map.entry("electricityCurrReading", new BigDecimal("178.00")),
								Map.entry("electricityRate", new BigDecimal("12.50")),
								Map.entry("waterPrevReading", new BigDecimal("10.00")),
								Map.entry("waterCurrReading", new BigDecimal("14.00")),
								Map.entry("waterRate", new BigDecimal("50.00")),
								Map.entry("dueDate", "2026-07-05")
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.electricityAmount").value(450.00))
				.andExpect(jsonPath("$.electricityConsumption").value(36.00))
				.andExpect(jsonPath("$.waterAmount").value(200.00))
				.andExpect(jsonPath("$.waterConsumption").value(4.00))
				.andExpect(jsonPath("$.utilitiesAmount").value(650.00))
				.andExpect(jsonPath("$.totalAmount").value(5650.00))
				.andReturn();

		long billId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

		// Record payment & verify receipt exposes electric/water breakdown
		MvcResult payRes = mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", billId,
								"amount", new BigDecimal("5650.00"),
								"method", "CASH",
								"paymentDate", LocalDate.now(clock).toString()
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long paymentId = objectMapper.readTree(payRes.getResponse().getContentAsString()).get("id").asLong();

		mockMvc.perform(get("/api/payments/" + paymentId + "/receipt")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.electricityAmount").value(450.00))
				.andExpect(jsonPath("$.electricityConsumption").value(36.00))
				.andExpect(jsonPath("$.waterAmount").value(200.00))
				.andExpect(jsonPath("$.waterConsumption").value(4.00));

		// Statement also exposes breakdown on bills
		mockMvc.perform(get("/api/tenants/" + tenant.getId() + "/statement")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bills[0].electricityAmount").value(450.00))
				.andExpect(jsonPath("$.bills[0].waterAmount").value(200.00));
	}

	@Test
	void bulkBillPreviewAndAtomicCreation() throws Exception {
		Room sharedRoom = createRoom("UPG-B1", 2, new BigDecimal("6000.00"));
		Tenant t1 = createTenant("Bulk Tenant Alpha", sharedRoom);
		Tenant t2 = createTenant("Bulk Tenant Beta", sharedRoom);
		Tenant unassigned = createTenant("Bulk Unassigned Gamma", null);
		String month = "2026-08";

		// Pre-bill t1 so preview marks t1 skipped ("Already billed") and unassigned skipped ("No room assigned")
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", t1.getId(),
								"billingMonth", month,
								"rentAmount", new BigDecimal("3000.00"),
								"utilitiesAmount", new BigDecimal("0.00"),
								"dueDate", "2026-08-05"
						))))
				.andExpect(status().isCreated());

		MvcResult previewRes = mockMvc.perform(get("/api/bills/bulk-preview")
						.param("billingMonth", month)
						.param("dueDate", "2026-08-10")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.billingMonth").value(month))
				.andExpect(jsonPath("$.defaultDueDate").value("2026-08-10"))
				.andReturn();

		JsonNode items = objectMapper.readTree(previewRes.getResponse().getContentAsString()).get("items");
		JsonNode t1Item = findByTenantId(items, t1.getId());
		JsonNode t2Item = findByTenantId(items, t2.getId());
		JsonNode unassignedItem = findByTenantId(items, unassigned.getId());

		assertThat(t1Item.get("eligible").asBoolean()).isFalse();
		assertThat(t1Item.get("skipReason").asString()).contains("Already billed");
		assertThat(unassignedItem.get("eligible").asBoolean()).isFalse();
		assertThat(unassignedItem.get("skipReason").asString()).isEqualTo("No room assigned");
		assertThat(t2Item.get("eligible").asBoolean()).isTrue();
		assertThat(t2Item.get("suggestedRent").decimalValue()).isEqualByComparingTo("3000.00");

		// Atomic rollback test: batch with 1 valid tenant (t2) + 1 invalid item (already-billed t1) -> neither saved!
		mockMvc.perform(post("/api/bills/bulk")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billingMonth", month,
								"dueDate", "2026-08-10",
								"items", List.of(
										Map.of("tenantId", t2.getId(), "rentAmount", new BigDecimal("3000.00")),
										Map.of("tenantId", t1.getId(), "rentAmount", new BigDecimal("3000.00"))
								)
						))))
				.andExpect(status().isConflict());
		assertThat(billRepository.existsByTenantIdAndBillingMonthAndStatusNot(t2.getId(), month, BillStatus.VOIDED)).isFalse();

		// Valid bulk create for t2 succeeds
		mockMvc.perform(post("/api/bills/bulk")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billingMonth", month,
								"dueDate", "2026-08-10",
								"items", List.of(Map.of(
										"tenantId", t2.getId(),
										"rentAmount", new BigDecimal("3000.00"),
										"electricityAmount", new BigDecimal("250.00"),
										"waterAmount", new BigDecimal("150.00")
								))
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.createdCount").value(1))
				.andExpect(jsonPath("$.totalBilledAmount").value(3400.00))
				.andExpect(jsonPath("$.bills[0].utilitiesAmount").value(400.00));
	}

	@Test
	void dbReceiptSequenceWorksPast9999AndIdempotencyKeyPreventsCashDoubleSubmit() throws Exception {
		Room room = createRoom("UPG-R1", 1, new BigDecimal("6000.00"));
		Tenant tenant = createTenant("Sequence Idempotency Tenant", room);

		Bill bill = new Bill();
		bill.setTenant(tenant);
		bill.setRoom(room);
		bill.setBillingMonth("2025-02");
		bill.setRentAmount(new BigDecimal("6000.00"));
		bill.setUtilitiesAmount(BigDecimal.ZERO.setScale(2));
		bill.setOtherChargesAmount(BigDecimal.ZERO.setScale(2));
		bill.setTotalAmount(new BigDecimal("6000.00"));
		bill.setPaidAmount(new BigDecimal("1000.00"));
		bill.setBalanceAmount(new BigDecimal("5000.00"));
		bill.setDueDate(LocalDate.of(2025, 2, 10));
		bill.setStatus(BillStatus.PARTIAL);
		bill.setCreatedBy(landlordUser);
		bill = billRepository.save(bill);

		// Seed existing receipt OR-202502-9999 directly to test > 9999 numeric ordering
		Payment seeded9999 = new Payment();
		seeded9999.setReceiptNumber("OR-202502-9999");
		seeded9999.setBill(bill);
		seeded9999.setTenant(tenant);
		seeded9999.setAmount(new BigDecimal("1000.00"));
		seeded9999.setMethod(PaymentMethod.CASH);
		seeded9999.setPaymentDate(LocalDate.of(2025, 2, 5));
		seeded9999.setRecordedBy(landlordUser);
		paymentRepository.save(seeded9999);

		// First payment with Idempotency-Key -> gets OR-202502-10000
		String idemKey = "cash-idem-key-unique-1";
		MvcResult pay1 = mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.header("Idempotency-Key", idemKey)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", bill.getId(),
								"amount", new BigDecimal("1500.00"),
								"method", "CASH",
								"paymentDate", "2025-02-06"
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.receiptNumber").value("OR-202502-10000"))
				.andReturn();
		long pay1Id = objectMapper.readTree(pay1.getResponse().getContentAsString()).get("id").asLong();

		// Duplicate double-submit with SAME Idempotency-Key -> returns same payment, NO duplicate charge!
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.header("Idempotency-Key", idemKey)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", bill.getId(),
								"amount", new BigDecimal("1500.00"),
								"method", "CASH",
								"paymentDate", "2025-02-06"
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(pay1Id))
				.andExpect(jsonPath("$.receiptNumber").value("OR-202502-10000"));

		// Mismatched payload replay with SAME Idempotency-Key -> 409 IDEMPOTENCY_KEY_CONFLICT!
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.header("Idempotency-Key", idemKey)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", bill.getId(),
								"amount", new BigDecimal("1200.00"),
								"method", "CASH",
								"paymentDate", "2025-02-06"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));

		// Different actor replaying SAME Idempotency-Key -> 409 IDEMPOTENCY_KEY_CONFLICT!
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.header("Idempotency-Key", idemKey)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", bill.getId(),
								"amount", new BigDecimal("1500.00"),
								"method", "CASH",
								"paymentDate", "2025-02-06"
						))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_CONFLICT"));

		// Next distinct payment -> gets OR-202502-10001 (proving sequence increments numerically past 10000!)
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.header("Idempotency-Key", "cash-idem-key-unique-2")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", bill.getId(),
								"amount", new BigDecimal("1000.00"),
								"method", "CASH",
								"paymentDate", "2025-02-07"
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.receiptNumber").value("OR-202502-10001"));

		Bill refreshed = billRepository.findById(bill.getId()).orElseThrow();
		// 1000 seeded + 1500 (once!) + 1000 = 3500 paid, 2500 balance
		assertThat(refreshed.getPaidAmount()).isEqualByComparingTo("3500.00");
		assertThat(refreshed.getBalanceAmount()).isEqualByComparingTo("2500.00");
		assertThat(receiptSequenceRepository.findById("202502")).isPresent()
				.get().extracting(rs -> rs.getLastSequence()).isEqualTo(10001);

		// Deleting pay1 removes its PaymentIdempotencyKey record
		assertThat(paymentIdempotencyKeyRepository.findById(idemKey)).isPresent();
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/payments/" + pay1Id)
						.param("reason", "Cleanup idempotency test")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isNoContent());
		assertThat(paymentIdempotencyKeyRepository.findById(idemKey)).isEmpty();
	}

	@Test
	void bulkBillPreviewRespectsPriorMonthsAndExcludesPreTransferRoomReadings() throws Exception {
		Room roomA = createRoom("UPG-TR-A", 1, new BigDecimal("5000.00"));
		Room roomB = createRoom("UPG-TR-B", 1, new BigDecimal("5500.00"));
		Tenant tenant = createTenant("Transfer Meter Tenant", roomA);

		// Create 2026-06 bill in Room A (elec 100 -> 200) and 2026-08 bill in Room A (elec 200 -> 350)
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.ofEntries(
								Map.entry("tenantId", tenant.getId()),
								Map.entry("billingMonth", "2026-06"),
								Map.entry("rentAmount", 5000),
								Map.entry("electricityPrevReading", 100),
								Map.entry("electricityCurrReading", 200),
								Map.entry("electricityRate", 12),
								Map.entry("dueDate", "2026-06-10")
						))))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.ofEntries(
								Map.entry("tenantId", tenant.getId()),
								Map.entry("billingMonth", "2026-08"),
								Map.entry("rentAmount", 5000),
								Map.entry("electricityPrevReading", 200),
								Map.entry("electricityCurrReading", 350),
								Map.entry("electricityRate", 12),
								Map.entry("dueDate", "2026-08-10")
						))))
				.andExpect(status().isCreated());

		// Backfilled preview for 2026-07 must use 2026-06 reading (200.00), NOT future 2026-08 (350.00)
		MvcResult backfillRes = mockMvc.perform(get("/api/bills/bulk-preview")
						.param("billingMonth", "2026-07")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode backfillItem = findByTenantId(
				objectMapper.readTree(backfillRes.getResponse().getContentAsString()).get("items"),
				tenant.getId()
		);
		assertThat(backfillItem.get("lastElectricityReading").decimalValue()).isEqualByComparingTo("200.00");

		// Transfer tenant to Room B -> preview for 2026-09 must NOT reuse Room A's meter readings
		roomB.setStatus(RoomStatus.AVAILABLE);
		roomRepository.save(roomB);
		mockMvc.perform(post("/api/tenants/" + tenant.getId() + "/transfer-room")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("targetRoomId", roomB.getId()))))
				.andExpect(status().isOk());

		MvcResult postTransferRes = mockMvc.perform(get("/api/bills/bulk-preview")
						.param("billingMonth", "2026-09")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andReturn();
		JsonNode postTransferItem = findByTenantId(
				objectMapper.readTree(postTransferRes.getResponse().getContentAsString()).get("items"),
				tenant.getId()
		);
		assertThat(postTransferItem.get("roomId").asLong()).isEqualTo(roomB.getId());
		assertThat(postTransferItem.get("lastElectricityReading").isNull()).isTrue();
	}

	@Test
	void collectionSummaryCsvExportsWithFormulaProtectionAndUncappedDropdowns() throws Exception {
		Room room = createRoom("UPG-C1", 1, new BigDecimal("4000.00"));
		Tenant tenant = createTenant("=SUM(A1:A2) Formula Tenant", room);
		LocalDate targetDate = LocalDate.of(2024, 11, 15);

		// Create 2 bills: 1 active overdue (with formula-injection note), 1 to be voided after payment
		MvcResult activeBillRes = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", tenant.getId(),
								"billingMonth", "2024-11",
								"rentAmount", new BigDecimal("4000.00"),
								"utilitiesAmount", new BigDecimal("500.00"),
								"dueDate", "2024-11-10",
								"notes", "@HYPERLINK(\"http://evil\")"
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long activeBillId = objectMapper.readTree(activeBillRes.getResponse().getContentAsString()).get("id").asLong();

		MvcResult voidBillRes = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", tenant.getId(),
								"billingMonth", "2024-10",
								"rentAmount", new BigDecimal("4000.00"),
								"utilitiesAmount", new BigDecimal("0.00"),
								"dueDate", "2024-10-10"
						))))
				.andExpect(status().isCreated())
				.andReturn();
		long voidBillId = objectMapper.readTree(voidBillRes.getResponse().getContentAsString()).get("id").asLong();

		// Record CASH payment as Caretaker and GCASH payment as Landlord on activeBill
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", activeBillId,
								"amount", new BigDecimal("1000.00"),
								"method", "CASH",
								"paymentDate", targetDate.toString(),
								"notes", "+cmd|' /C calc'!A0"
						))))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", activeBillId,
								"amount", new BigDecimal("1500.00"),
								"method", "GCASH",
								"referenceNumber", "5024 1115 8839 2",
								"paymentDate", targetDate.toString()
						))))
				.andExpect(status().isCreated());

		// Record payment on voidBill then void it -> must count ONLY in voidedBillPaymentsTotal!
		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", voidBillId,
								"amount", new BigDecimal("800.00"),
								"method", "CASH",
								"paymentDate", targetDate.toString()
						))))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/api/bills/" + voidBillId + "/void")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"reason", "Billing error",
								"paymentHandlingNote", "Refunded in cash"
						))))
				.andExpect(status().isOk());

		// Verify collection-summary isolates active vs voided-bill payments and splits by recorder
		mockMvc.perform(get("/api/payments/collection-summary")
						.param("dateFrom", targetDate.toString())
						.param("dateTo", targetDate.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cashTotal").value(1000.00))
				.andExpect(jsonPath("$.gcashTotal").value(1500.00))
				.andExpect(jsonPath("$.bankTransferTotal").value(0.00))
				.andExpect(jsonPath("$.activeTotal").value(2500.00))
				.andExpect(jsonPath("$.paymentCount").value(2))
				.andExpect(jsonPath("$.voidedBillPaymentsTotal").value(800.00))
				.andExpect(jsonPath("$.voidedBillPaymentCount").value(1))
				.andExpect(jsonPath("$.byRecorder.length()").value(2));

		// Verify CSV exports have UTF-8 BOM, attachment header, and formula-injection escaping
		MvcResult billsCsvRes = mockMvc.perform(get("/api/bills/export.csv")
						.param("tenantId", String.valueOf(tenant.getId()))
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("rizwill-bills.csv")))
				.andReturn();
		String billsCsv = new String(billsCsvRes.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(billsCsv).startsWith(CsvUtils.UTF8_BOM);
		assertThat(billsCsv).contains("'=SUM(A1:A2) Formula Tenant");
		assertThat(billsCsv).contains("'@HYPERLINK");

		MvcResult paymentsCsvRes = mockMvc.perform(get("/api/payments/export.csv")
						.param("dateFrom", targetDate.toString())
						.param("dateTo", targetDate.toString())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("rizwill-payments.csv")))
				.andReturn();
		String paymentsCsv = new String(paymentsCsvRes.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(paymentsCsv).startsWith(CsvUtils.UTF8_BOM);
		assertThat(paymentsCsv).contains("'+cmd|");

		MvcResult overdueCsvRes = mockMvc.perform(get("/api/bills/overdue/export.csv")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("rizwill-overdue-bills.csv")))
				.andReturn();
		String overdueCsv = new String(overdueCsvRes.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(overdueCsv).startsWith(CsvUtils.UTF8_BOM);
		assertThat(overdueCsv).contains("'=SUM(A1:A2) Formula Tenant");

		// Verify uncapped dropdown endpoints /api/bills/payable and /api/tenants/options
		mockMvc.perform(get("/api/bills/payable")
						.param("search", "Formula Tenant")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id", hasItem((int) activeBillId)))
				.andExpect(jsonPath("$.length()").value(1));

		mockMvc.perform(get("/api/tenants/options")
						.param("status", "ACTIVE")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].id", hasItem(tenant.getId().intValue())))
				.andExpect(jsonPath("$[*].roomNumber", hasItem("UPG-C1")));
	}

	@Test
	void centralizedSettingsAndBulkMeterGenerationWorkEndToEnd() throws Exception {
		String landlordToken = login(LANDLORD_EMAIL, LANDLORD_PASS);
		String caretakerToken = login(CARETAKER_EMAIL, CARETAKER_PASS);

		// 1. Verify all 5 centralized settings are seeded and readable
		MvcResult listRes = mockMvc.perform(get("/api/settings")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[*].settingKey", hasItem("default_electricity_rate")))
				.andExpect(jsonPath("$[*].settingKey", hasItem("default_water_rate")))
				.andExpect(jsonPath("$[*].settingKey", hasItem("default_bill_due_day")))
				.andExpect(jsonPath("$[*].settingKey", hasItem("repair_auto_approve_limit")))
				.andExpect(jsonPath("$[*].settingKey", hasItem("repair_caretaker_overrun_percent")))
				.andReturn();
		assertThat(objectMapper.readTree(listRes.getResponse().getContentAsString()).size()).isGreaterThanOrEqualTo(5);

		// 2. Caretakers cannot update centralized settings (403)
		mockMvc.perform(put("/api/settings/default_electricity_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "15.00"))))
				.andExpect(status().isForbidden());

		// 3. Invalid setting values return 422
		mockMvc.perform(put("/api/settings/default_electricity_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "0"))))
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("INVALID_SETTING_VALUE"));

		mockMvc.perform(put("/api/settings/default_bill_due_day")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "31"))))
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("INVALID_SETTING_VALUE"));

		mockMvc.perform(put("/api/settings/repair_caretaker_overrun_percent")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "-5"))))
				.andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("INVALID_SETTING_VALUE"));

		// 4. Landlord updates utility rates and due day, and verify bulk-preview reflects them
		mockMvc.perform(put("/api/settings/default_electricity_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "13.25"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.settingValue").value("13.25"));

		mockMvc.perform(put("/api/settings/default_water_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "45.00"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.settingValue").value("45.00"));

		mockMvc.perform(put("/api/settings/default_bill_due_day")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "10"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.settingValue").value("10"));

		Room room = createRoom("UPG-SET-1", 1, new BigDecimal("5000.00"));
		Tenant tenant = createTenant("Meter Bulk Tenant", room);

		// Create prior month bill with meter readings (Elec curr = 150.00, Water curr = 40.00)
		mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.ofEntries(
								Map.entry("tenantId", tenant.getId()),
								Map.entry("billingMonth", "2026-08"),
								Map.entry("rentAmount", 5000),
								Map.entry("electricityPrevReading", 100),
								Map.entry("electricityCurrReading", 150),
								Map.entry("electricityRate", 12),
								Map.entry("waterPrevReading", 30),
								Map.entry("waterCurrReading", 40),
								Map.entry("waterRate", 40),
								Map.entry("otherChargesAmount", 0),
								Map.entry("dueDate", "2026-08-10")
						))))
				.andExpect(status().isCreated());

		// Preview 2026-09 without explicit dueDate -> receives configured due day 10 + rates + prior meter readings
		MvcResult previewRes = mockMvc.perform(get("/api/bills/bulk-preview")
						.param("billingMonth", "2026-09")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.defaultDueDate").value("2026-09-10"))
				.andExpect(jsonPath("$.defaultElectricityRate").value(13.25))
				.andExpect(jsonPath("$.defaultWaterRate").value(45.00))
				.andReturn();

		JsonNode previewJson = objectMapper.readTree(previewRes.getResponse().getContentAsString());
		JsonNode meterItem = findByTenantId(previewJson.get("items"), tenant.getId());
		assertThat(meterItem.get("eligible").asBoolean()).isTrue();
		assertThat(meterItem.get("lastElectricityReading").decimalValue()).isEqualByComparingTo("150.00");
		assertThat(meterItem.get("lastWaterReading").decimalValue()).isEqualByComparingTo("40.00");

		// 5. Submit bulk bills using meter readings: (250 - 150) * 13.25 = 1325.00; (46 - 40) * 45.00 = 270.00; Total = 6595.00
		mockMvc.perform(post("/api/bills/bulk")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billingMonth", "2026-09",
								"dueDate", "2026-09-10",
								"items", List.of(Map.ofEntries(
										Map.entry("tenantId", tenant.getId()),
										Map.entry("rentAmount", 5000),
										Map.entry("electricityPrevReading", 150),
										Map.entry("electricityCurrReading", 250),
										Map.entry("electricityRate", 13.25),
										Map.entry("waterPrevReading", 40),
										Map.entry("waterCurrReading", 46),
										Map.entry("waterRate", 45.00),
										Map.entry("otherChargesAmount", 0)
								))
						))))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.createdCount").value(1))
				.andExpect(jsonPath("$.bills[0].electricityAmount").value(1325.00))
				.andExpect(jsonPath("$.bills[0].waterAmount").value(270.00))
				.andExpect(jsonPath("$.bills[0].utilitiesAmount").value(1595.00))
				.andExpect(jsonPath("$.bills[0].totalAmount").value(6595.00));

		// Restore centralized settings defaults
		mockMvc.perform(put("/api/settings/default_electricity_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "12.50"))))
				.andExpect(status().isOk());
		mockMvc.perform(put("/api/settings/default_water_rate")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "50.00"))))
				.andExpect(status().isOk());
		mockMvc.perform(put("/api/settings/default_bill_due_day")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("settingValue", "5"))))
				.andExpect(status().isOk());
	}

	private JsonNode findByTenantId(JsonNode items, Long tenantId) {
		for (JsonNode n : items) {
			if (n.get("tenantId").asLong() == tenantId) {
				return n;
			}
		}
		throw new AssertionError("Tenant ID " + tenantId + " not found in bulk preview");
	}

	private Room createRoom(String roomNumber, int capacity, BigDecimal monthlyRate) {
		Room room = new Room();
		room.setRoomNumber(roomNumber);
		room.setNormalizedRoomNumber(roomNumber.toUpperCase());
		room.setType(capacity == 1 ? RoomType.SINGLE : RoomType.DOUBLE);
		room.setCapacity(capacity);
		room.setMonthlyRate(monthlyRate);
		room.setStatus(RoomStatus.OCCUPIED);
		return roomRepository.save(room);
	}

	private Tenant createTenant(String fullName, Room room) {
		int idx = SEQ.incrementAndGet();
		Tenant t = new Tenant();
		t.setFullName(fullName);
		t.setNormalizedName(fullName.toLowerCase());
		t.setContactNumber("0917777" + String.format("%04d", idx));
		t.setMoveInDate(LocalDate.of(2024, 1, 1));
		t.setStatus(TenantStatus.ACTIVE);
		t.setRoom(room);
		return tenantRepository.save(t);
	}

	private String login(String email, String password) throws Exception {
		MvcResult res = mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asString();
	}
}
