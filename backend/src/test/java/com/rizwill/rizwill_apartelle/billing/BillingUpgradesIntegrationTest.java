package com.rizwill.rizwill_apartelle.billing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.BillStatus;
import com.rizwill.rizwill_apartelle.Enum.PaymentMethod;
import com.rizwill.rizwill_apartelle.Enum.Role;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomType;
import com.rizwill.rizwill_apartelle.Enum.TenantStatus;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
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
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

	private MockMvc mockMvc;
	private String landlordToken;
	private String caretakerToken;
	private User landlordUser;

	@BeforeEach
	void setUp() throws Exception {
		this.mockMvc = MockMvcBuilders.webAppContextSetup(wac)
				.apply(SecurityMockMvcConfigurers.springSecurity())
				.build();

		this.landlordUser = userRepository.findByEmailIgnoreCase(LANDLORD_EMAIL).orElseGet(() -> {
			User u = new User();
			u.setFullName("Test Landlord");
			u.setEmail(LANDLORD_EMAIL);
			u.setRole(Role.LANDLORD);
			return u;
		});
		landlordUser.setPasswordHash(passwordEncoder.encode(LANDLORD_PASS));
		landlordUser.setActive(true);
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
		userRepository.save(caretaker);

		this.landlordToken = login(LANDLORD_EMAIL, LANDLORD_PASS);
		this.caretakerToken = login(CARETAKER_EMAIL, CARETAKER_PASS);
	}

	@Test
	void receiptNumberingWorksPast9999AndExposesReceiptAndStatement() throws Exception {
		Room room = createRoom("UPG-R1", 1, new BigDecimal("6000.00"));
		Tenant tenant = createTenant("Receipt Sequence Tenant", room);

		Bill bill = new Bill();
		bill.setTenant(tenant);
		bill.setRoom(room);
		bill.setBillingMonth("2025-02");
		bill.setRentAmount(new BigDecimal("5000.00"));
		bill.setUtilitiesAmount(new BigDecimal("650.00"));
		bill.setOtherChargesAmount(new BigDecimal("350.00"));
		bill.setTotalAmount(new BigDecimal("6000.00"));
		bill.setPaidAmount(new BigDecimal("1000.00"));
		bill.setBalanceAmount(new BigDecimal("5000.00"));
		bill.setDueDate(LocalDate.of(2025, 2, 10));
		bill.setStatus(BillStatus.PARTIAL);
		bill = billRepository.save(bill);

		Payment seeded9999 = new Payment();
		seeded9999.setReceiptNumber("OR-202502-9999");
		seeded9999.setBill(bill);
		seeded9999.setTenant(tenant);
		seeded9999.setAmount(new BigDecimal("1000.00"));
		seeded9999.setMethod(PaymentMethod.CASH);
		seeded9999.setPaymentDate(LocalDate.of(2025, 2, 5));
		seeded9999.setRecordedBy(landlordUser);
		paymentRepository.save(seeded9999);

		MvcResult pay1 = mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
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

		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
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
		assertThat(refreshed.getPaidAmount()).isEqualByComparingTo("3500.00");
		assertThat(refreshed.getBalanceAmount()).isEqualByComparingTo("2500.00");

		mockMvc.perform(get("/api/payments/" + pay1Id + "/receipt")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.receiptNumber").value("OR-202502-10000"))
				.andExpect(jsonPath("$.utilitiesAmount").value(650.00));

		mockMvc.perform(get("/api/tenants/" + tenant.getId() + "/statement")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.bills[0].utilitiesAmount").value(650.00));
	}

	@Test
	void collectionSummaryIsolatesVoidedPaymentsAndUncappedDropdownsWork() throws Exception {
		Room room = createRoom("UPG-C1", 1, new BigDecimal("4000.00"));
		Tenant tenant = createTenant("Summary Dropdown Tenant", room);
		LocalDate targetDate = LocalDate.of(2024, 11, 15);

		MvcResult activeBillRes = mockMvc.perform(post("/api/bills")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + landlordToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"tenantId", tenant.getId(),
								"billingMonth", "2024-11",
								"rentAmount", new BigDecimal("4000.00"),
								"utilitiesAmount", new BigDecimal("500.00"),
								"dueDate", "2024-11-10"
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

		mockMvc.perform(post("/api/payments")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + caretakerToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of(
								"billId", activeBillId,
								"amount", new BigDecimal("1000.00"),
								"method", "CASH",
								"paymentDate", targetDate.toString()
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
						.content(objectMapper.writeValueAsString(Map.of("reason", "Billing error"))))
				.andExpect(status().isOk());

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

		mockMvc.perform(get("/api/bills/payable")
						.param("search", "Summary Dropdown Tenant")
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

	private Room createRoom(String roomNumber, int capacity, BigDecimal monthlyRate) {
		Room room = new Room();
		room.setRoomNumber(roomNumber);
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
