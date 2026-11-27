package com.rizwill.rizwill_apartelle.Seed;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Payment;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Repository.BlocklistEntryRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistReasonCategory;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;
import com.rizwill.rizwill_apartelle.Dto.RepairHistoryEntry;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Service.RoomService;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Repository.UserRepository;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;
import com.rizwill.rizwill_apartelle.Repository.VisitorLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("!test")
@ConditionalOnProperty(name = "app.seed.demo-data", havingValue = "true", matchIfMissing = false)
@Order(3)
public class DemoDataSeeder implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

	private final UserRepository userRepository;
	private final RoomRepository roomRepository;
	private final TenantRepository tenantRepository;
	private final BillRepository billRepository;
	private final PaymentRepository paymentRepository;
	private final RepairRequestRepository repairRepository;
	private final BlocklistEntryRepository blocklistRepository;
	private final VisitorLogRepository visitorLogRepository;
	private final AuditLogRepository auditLogRepository;
	private final PasswordEncoder passwordEncoder;
	private final ObjectMapper objectMapper;
	private final Clock clock;
	private final String caretakerPassword;
	private final String tempPassword;

	public DemoDataSeeder(
			UserRepository userRepository,
			RoomRepository roomRepository,
			TenantRepository tenantRepository,
			BillRepository billRepository,
			PaymentRepository paymentRepository,
			RepairRequestRepository repairRepository,
			BlocklistEntryRepository blocklistRepository,
			VisitorLogRepository visitorLogRepository,
			AuditLogRepository auditLogRepository,
			PasswordEncoder passwordEncoder,
			ObjectMapper objectMapper,
			Clock clock,
			@Value("${app.seed.caretaker-password:Caretaker@2026!}") String caretakerPassword,
			@Value("${app.seed.temp-password:TempPass@2026!}") String tempPassword
	) {
		this.userRepository = userRepository;
		this.roomRepository = roomRepository;
		this.tenantRepository = tenantRepository;
		this.billRepository = billRepository;
		this.paymentRepository = paymentRepository;
		this.repairRepository = repairRepository;
		this.blocklistRepository = blocklistRepository;
		this.visitorLogRepository = visitorLogRepository;
		this.auditLogRepository = auditLogRepository;
		this.passwordEncoder = passwordEncoder;
		this.objectMapper = objectMapper;
		this.clock = clock;
		this.caretakerPassword = caretakerPassword;
		this.tempPassword = tempPassword;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (roomRepository.count() > 0) {
			return;
		}

		User landlord = userRepository.findFirstByRole(Role.LANDLORD).orElse(null);
		if (landlord == null) {
			log.warn("Skipping demo data seeding because no Landlord account exists.");
			return;
		}

		LocalDate today = LocalDate.now(clock);
		LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
		Instant nowInstant = clock.instant();
		YearMonth currentYm = YearMonth.from(today);
		YearMonth prevYm = currentYm.minusMonths(1);
		String currentMonthStr = currentYm.toString();
		String prevMonthStr = prevYm.toString();
		String ymCompact = String.format("%04d%02d", currentYm.getYear(), currentYm.getMonthValue());

		// 1. Caretaker accounts (active, disabled, temporary password)
		User activeCaretaker = createUserIfMissing(
				"Elena Bautista", "caretaker@rizwill.ph", caretakerPassword, true, false);
		User disabledCaretaker = createUserIfMissing(
				"Marco Villanueva", "disabled.caretaker@rizwill.ph", caretakerPassword, false, false);
		User tempCaretaker = createUserIfMissing(
				"Jessa Mae Ramos", "new.caretaker@rizwill.ph", tempPassword, true, true);

		// 2. 12 Rooms (9 OCCUPIED, 2 AVAILABLE including 1 partially occupied, 1 UNAVAILABLE)
		Room r101 = saveRoom("101", RoomType.SINGLE, 1, "4500.00", RoomStatus.OCCUPIED, "Ground floor, near main gate");
		Room r102 = saveRoom("102", RoomType.SINGLE, 1, "4500.00", RoomStatus.OCCUPIED, "Ground floor, garden view");
		Room r103 = saveRoom("103", RoomType.DOUBLE, 2, "6000.00", RoomStatus.OCCUPIED, "Two single beds with study desks");
		Room r104 = saveRoom("104", RoomType.DOUBLE, 2, "6000.00", RoomStatus.AVAILABLE, "1 bed slot still available");
		Room r201 = saveRoom("201", RoomType.SINGLE, 1, "4800.00", RoomStatus.OCCUPIED, "Second floor corner unit");
		Room r202 = saveRoom("202", RoomType.DOUBLE, 2, "6400.00", RoomStatus.OCCUPIED, "Second floor with balcony");
		Room r203 = saveRoom("203", RoomType.STUDIO, 1, "7500.00", RoomStatus.OCCUPIED, "Air-conditioned studio with private bath");
		Room r204 = saveRoom("204", RoomType.QUAD, 4, "10000.00", RoomStatus.OCCUPIED, "Four-bed shared room with lockers");
		Room r301 = saveRoom("301", RoomType.STUDIO, 1, "7800.00", RoomStatus.OCCUPIED, "Top floor quiet studio");
		Room r302 = saveRoom("302", RoomType.SINGLE, 1, "4800.00", RoomStatus.OCCUPIED, "Third floor near laundry area");
		Room r303 = saveRoom("303", RoomType.DOUBLE, 2, "6200.00", RoomStatus.AVAILABLE, "Freshly painted, ready for move-in");
		Room r304 = saveRoom("304", RoomType.SINGLE, 1, "4800.00", RoomStatus.UNAVAILABLE, "Under plumbing and ceiling renovation");

		// 3. 18 Tenants (15 active in rooms, 1 active unassigned, 2 moved-out)
		Tenant t101 = saveTenant("Maria Clara Santos", "09172341101", "Lorna Santos", "09182341101", today.minusMonths(8), null, TenantStatus.ACTIVE, r101);
		Tenant t102 = saveTenant("Jose Miguel Reyes", "09172341102", "Eduardo Reyes", "09182341102", today.minusMonths(6), null, TenantStatus.ACTIVE, r102);
		Tenant t103a = saveTenant("Kristine Joy Mendoza", "09172341103", "Teresita Mendoza", "09182341103", today.minusMonths(5), null, TenantStatus.ACTIVE, r103);
		Tenant t103b = saveTenant("Aira Mae Dizon", "09172341104", "Nora Dizon", "09182341104", today.minusMonths(5), null, TenantStatus.ACTIVE, r103);
		Tenant t104 = saveTenant("Mark Anthony Navarro", "09172341105", "Danilo Navarro", "09182341105", today.minusMonths(4), null, TenantStatus.ACTIVE, r104);
		Tenant t201 = saveTenant("Camille Anne Flores", "09172341106", "Evelyn Flores", "09182341106", today.minusMonths(7), null, TenantStatus.ACTIVE, r201);
		Tenant t202a = saveTenant("Rafael Luis Garcia", "09172341107", "Rolando Garcia", "09182341107", today.minusMonths(9), null, TenantStatus.ACTIVE, r202);
		Tenant t202b = saveTenant("Paolo Vincent Torres", "09172341108", "Marisol Torres", "09182341108", today.minusMonths(3), null, TenantStatus.ACTIVE, r202);
		Tenant t203 = saveTenant("Patricia Isabel Lim", "09172341109", "Henry Lim", "09182341109", today.minusMonths(10), null, TenantStatus.ACTIVE, r203);
		Tenant t204a = saveTenant("Jericho Paul Ramos", "09172341110", "Susan Ramos", "09182341110", today.minusMonths(4), null, TenantStatus.ACTIVE, r204);
		Tenant t204b = saveTenant("Kevin Bryle Castillo", "09172341111", "Arlene Castillo", "09182341111", today.minusMonths(4), null, TenantStatus.ACTIVE, r204);
		Tenant t204c = saveTenant("Joshua Carlo Perez", "09172341112", "Ramon Perez", "09182341112", today.minusMonths(3), null, TenantStatus.ACTIVE, r204);
		Tenant t204d = saveTenant("Aldrin Neil Mercado", "09172341113", "fe Mercado", "09182341113", today.minusMonths(2), null, TenantStatus.ACTIVE, r204);
		Tenant t301 = saveTenant("Bea Angelica Cruz", "09172341114", "Cynthia Cruz", "09182341114", today.minusMonths(6), null, TenantStatus.ACTIVE, r301);
		Tenant t302 = saveTenant("Gabriel Nico Salazar", "09172341115", "Arturo Salazar", "09182341115", today.minusMonths(2), null, TenantStatus.ACTIVE, r302);

		// Active tenant with NO room assigned yet (for Assign Room demo)
		saveTenant("Ramoncito Aquino", "09172341116", "Liza Aquino", "09182341116", today.minusDays(2), null, TenantStatus.ACTIVE, null);

		// 2 MOVED_OUT tenants (one this month, one last month)
		LocalDate movedOutThisMonth = today.getDayOfMonth() > 3 ? today.minusDays(3) : today;
		Tenant tMovedThisMonth = saveTenant("Clarissa Ocampo", "09172341117", "Victor Ocampo", "09182341117", today.minusMonths(7), movedOutThisMonth, TenantStatus.MOVED_OUT, r303);
		saveTenant("Dante Soriano", "09172341118", "Elena Soriano", "09182341118", today.minusMonths(12), prevYm.atDay(18), TenantStatus.MOVED_OUT, r304);

		// 4. Bills & Payments (PAID, PARTIAL, UNPAID zero-payment, OVERDUE 5-25 days, VOIDED with payment)
		// PAID via CASH (with electric & water meter readings: 142 -> 178 kWh * 12.50 = 450.00 + water 200.00 = 650.00)
		Bill b101 = saveBill(t101, r101, currentMonthStr, "4500.00", "650.00", "0.00", null,
				today.minusDays(2), BillStatus.PAID, "5150.00", "0.00", "Paid on time", landlord, null, null, null, null);
		b101.setElectricityPrevReading(new BigDecimal("142.00"));
		b101.setElectricityCurrReading(new BigDecimal("178.00"));
		b101.setElectricityRate(new BigDecimal("12.5000"));
		b101.setElectricityAmount(new BigDecimal("450.00"));
		b101.setWaterAmount(new BigDecimal("200.00"));
		b101 = billRepository.save(b101);
		savePayment("OR-" + ymCompact + "-0001", b101, t101, "5150.00", PaymentMethod.CASH, null, null,
				today.minusDays(3), "Full cash payment at front desk", activeCaretaker);

		// PAID via GCASH (with electric meter reading: 88 -> 112 kWh * 12.50 = 300.00 + water 150.00 = 450.00)
		Bill b103a = saveBill(t103a, r103, currentMonthStr, "3000.00", "450.00", "0.00", null,
				today.minusDays(1), BillStatus.PAID, "3450.00", "0.00", null, activeCaretaker, null, null, null, null);
		b103a.setElectricityPrevReading(new BigDecimal("88.00"));
		b103a.setElectricityCurrReading(new BigDecimal("112.00"));
		b103a.setElectricityRate(new BigDecimal("12.5000"));
		b103a.setElectricityAmount(new BigDecimal("300.00"));
		b103a.setWaterAmount(new BigDecimal("150.00"));
		b103a = billRepository.save(b103a);
		savePayment("OR-" + ymCompact + "-0002", b103a, t103a, "3450.00", PaymentMethod.GCASH,
				"1028 4931 0742 5", "1028493107425", today.minusDays(2), "Verified GCash receipt", activeCaretaker);

		// PAID via BANK_TRANSFER (with both electric & water meter readings: 310 -> 382 kWh * 12.50 = 900.00 + 14 -> 18 m3 * 50.00 = 200.00)
		Bill b203 = saveBill(t203, r203, currentMonthStr, "7500.00", "1100.00", "200.00", "Wi-Fi router upgrade fee",
				today.plusDays(3), BillStatus.PAID, "8800.00", "0.00", null, landlord, null, null, null, null);
		b203.setElectricityPrevReading(new BigDecimal("310.00"));
		b203.setElectricityCurrReading(new BigDecimal("382.00"));
		b203.setElectricityRate(new BigDecimal("12.5000"));
		b203.setElectricityAmount(new BigDecimal("900.00"));
		b203.setWaterPrevReading(new BigDecimal("14.00"));
		b203.setWaterCurrReading(new BigDecimal("18.00"));
		b203.setWaterRate(new BigDecimal("50.0000"));
		b203.setWaterAmount(new BigDecimal("200.00"));
		b203 = billRepository.save(b203);
		savePayment("OR-" + ymCompact + "-0003", b203, t203, "8800.00", PaymentMethod.BANK_TRANSFER,
				"BPI-2026-441098", "BPI2026441098", today.minusDays(1), "BPI online fund transfer", landlord);

		// PARTIAL + OVERDUE (8 days past due)
		Bill b102 = saveBill(t102, r102, prevMonthStr, "4500.00", "700.00", "0.00", null,
				today.minusDays(8), BillStatus.PARTIAL, "2500.00", "2700.00", "Promised balance this Friday", activeCaretaker, null, null, null, null);
		savePayment("OR-" + ymCompact + "-0004", b102, t102, "2500.00", PaymentMethod.GCASH,
				"9041 7283 5519 2", "9041728355192", today.minusDays(5), "Partial rent installment", activeCaretaker);

		// OVERDUE UNPAID (24 days past due — oldest!)
		saveBill(t201, r201, prevMonthStr, "4800.00", "600.00", "0.00", null,
				today.minusDays(24), BillStatus.UNPAID, "0.00", "5400.00", "Follow-up SMS sent", landlord, null, null, null, null);

		// OVERDUE UNPAID (15 days past due)
		saveBill(t202a, r202, prevMonthStr, "3200.00", "520.00", "0.00", null,
				today.minusDays(15), BillStatus.UNPAID, "0.00", "3720.00", null, activeCaretaker, null, null, null, null);

		// OVERDUE UNPAID (6 days past due, on same tenant t201 to demonstrate multi-bill tenant grouping)
		saveBill(t201, r201, currentMonthStr, "4800.00", "650.00", "0.00", null,
				today.minusDays(6), BillStatus.UNPAID, "0.00", "5450.00", null, activeCaretaker, null, null, null, null);

		// UNPAID (not yet overdue, ZERO payments -> Landlord can demonstrate Delete Bill!)
		saveBill(t301, r301, currentMonthStr, "7800.00", "950.00", "0.00", null,
				today.plusDays(10), BillStatus.UNPAID, "0.00", "8750.00", "Current month billing", activeCaretaker, null, null, null, null);

		// UNPAID (not yet overdue, active tenant t104 for move-out warning demo)
		saveBill(t104, r104, currentMonthStr, "6000.00", "550.00", "0.00", null,
				today.plusDays(7), BillStatus.UNPAID, "0.00", "6550.00", null, activeCaretaker, null, null, null, null);

		// VOIDED bill WITH an existing payment + paymentHandlingNote
		Bill bVoided = saveBill(tMovedThisMonth, r303, prevMonthStr, "6200.00", "400.00", "0.00", null,
				prevYm.atDay(15), BillStatus.VOIDED, "2000.00", "4600.00", "Original pre-move-out bill", activeCaretaker,
				"Superseded by prorated final move-out settlement.",
				"Refunded ₱2,000.00 in cash to tenant at move-out clearance.",
				nowInstant.minus(3, ChronoUnit.DAYS), landlord);
		savePayment("OR-" + ymCompact + "-0005", bVoided, tMovedThisMonth, "2000.00", PaymentMethod.CASH, null, null,
				today.minusDays(12), "Deposit payment before bill was voided", activeCaretaker);

		// 5. Repair Requests across every lifecycle state
		// 2 URGENT PENDING_APPROVAL (> ₱500)
		saveRepair(r202, RepairCategory.PLUMBING, "Burst under-sink supply pipe causing water pooling in bathroom.",
				RepairPriority.URGENT, "1850.00", null, RepairStatus.PENDING_APPROVAL,
				today.minusDays(2), activeCaretaker, false, null, null, null, null, null,
				null, null, null, null, null, null, null, null, null, 0,
				List.of(historyEntry("CREATED", now.minusDays(2), activeCaretaker,
						"Submitted for Landlord approval (exceeds ₱500.00 auto-approve limit).",
						"1850.00", null, RepairPriority.URGENT, RepairCategory.PLUMBING)));

		saveRepair(r103, RepairCategory.ELECTRICAL, "Main bedroom circuit breaker tripping repeatedly when electric fan runs.",
				RepairPriority.URGENT, "2400.00", null, RepairStatus.PENDING_APPROVAL,
				today.minusDays(1), activeCaretaker, false, null, null, null, null, null,
				null, null, null, null, null, null, null, null, null, 0,
				List.of(historyEntry("CREATED", now.minusDays(1), activeCaretaker,
						"Urgent electrical inspection quote from licensed electrician.",
						"2400.00", null, RepairPriority.URGENT, RepairCategory.ELECTRICAL)));

		// 1 MEDIUM PENDING_APPROVAL (> ₱500)
		saveRepair(r301, RepairCategory.CARPENTRY, "Loose wardrobe cabinet hinges and swollen bathroom door edge.",
				RepairPriority.MEDIUM, "950.00", null, RepairStatus.PENDING_APPROVAL,
				today.minusDays(3), activeCaretaker, false, null, null, null, null, null,
				null, null, null, null, null, null, null, null, null, 0,
				List.of(historyEntry("CREATED", now.minusDays(3), activeCaretaker,
						"Carpenter estimate submitted for Landlord approval.",
						"950.00", null, RepairPriority.MEDIUM, RepairCategory.CARPENTRY)));

		// 1 APPROVED (auto-approved <= ₱500)
		saveRepair(r104, RepairCategory.LOCK_KEY, "Replace sticking brass doorknob cylinder and duplicate 2 spare keys.",
				RepairPriority.HIGH, "380.00", null, RepairStatus.APPROVED,
				today.minusDays(1), activeCaretaker, true, null, now.minusDays(1), null, null, null,
				null, null, null, null, null, null, null, null, null, 0,
				List.of(
						historyEntry("CREATED", now.minusDays(1), activeCaretaker,
								"Repair request created.", "380.00", null, RepairPriority.HIGH, RepairCategory.LOCK_KEY),
						historyEntry("AUTO_APPROVED", now.minusDays(1), activeCaretaker,
								"Auto-approved (estimated cost ₱380.00 is within the ₱500.00 limit).",
								"380.00", null, RepairPriority.HIGH, RepairCategory.LOCK_KEY)
				));

		// 1 IN_PROGRESS (dispatched)
		saveRepair(r203, RepairCategory.APPLIANCE, "Window-type aircon not cooling; needs cleaning and capacitor replacement.",
				RepairPriority.HIGH, "1200.00", null, RepairStatus.IN_PROGRESS,
				today.minusDays(4), activeCaretaker, false, landlord, now.minusDays(3), null, null, null,
				null, null, null, "Kuya Jun Refrigeration", "09174418820", now.minusDays(2), null, null, null, 0,
				List.of(
						historyEntry("CREATED", now.minusDays(4), activeCaretaker,
								"Submitted for approval.", "1200.00", null, RepairPriority.HIGH, RepairCategory.APPLIANCE),
						historyEntry("APPROVED", now.minusDays(3), landlord,
								"Approved by Landlord.", "1200.00", null, RepairPriority.HIGH, RepairCategory.APPLIANCE),
						historyEntry("DISPATCHED", now.minusDays(2), activeCaretaker,
								"Dispatched Kuya Jun Refrigeration.", "1200.00", null, RepairPriority.HIGH, RepairCategory.APPLIANCE)
				));

		// 2 DONE resolved THIS month (for monthly repair cost summary)
		LocalDate resolvedThisMonth1 = today.getDayOfMonth() > 2 ? today.minusDays(2) : today;
		saveRepair(r101, RepairCategory.PLUMBING, "Replaced leaking lavatory faucet cartridge and teflon seal.",
				RepairPriority.MEDIUM, "600.00", "650.00", RepairStatus.DONE,
				today.minusDays(7), activeCaretaker, false, landlord, now.minusDays(6), null, null, null,
				null, null, null, "Mang Tony Plumbing", "09175529910", now.minusDays(5),
				resolvedThisMonth1, activeCaretaker, now.minusDays(2), 0,
				List.of(historyEntry("COMPLETED", now.minusDays(2), activeCaretaker,
						"Completed and tested leak-free.", "600.00", "650.00", RepairPriority.MEDIUM, RepairCategory.PLUMBING)));

		LocalDate resolvedThisMonth2 = today.getDayOfMonth() > 1 ? today.minusDays(1) : today;
		saveRepair(r304, RepairCategory.PAINTING_WALLS, "Patched ceiling water stain and repainted interior wall.",
				RepairPriority.LOW, "1500.00", "1450.00", RepairStatus.DONE,
				today.minusDays(9), landlord, false, landlord, now.minusDays(8), null, null, null,
				null, null, null, "Reyes Painting Crew", "09184427711", now.minusDays(6),
				resolvedThisMonth2, landlord, now.minusDays(1), 0,
				List.of(historyEntry("COMPLETED", now.minusDays(1), landlord,
						"Wall repainting completed.", "1500.00", "1450.00", RepairPriority.LOW, RepairCategory.PAINTING_WALLS)));

		// 1 REJECTED (with reason + history so Resubmit demo works)
		saveRepair(r204, RepairCategory.APPLIANCE, "Replace shared corridor electric fan with industrial stand fan.",
				RepairPriority.LOW, "3200.00", null, RepairStatus.REJECTED,
				today.minusDays(5), activeCaretaker, false, null, null,
				"Quote is too high; please get a second quote under ₱1,800 or repair the existing motor.",
				landlord, now.minusDays(4), null, null, null, null, null, null, null, null, null, 0,
				List.of(
						historyEntry("CREATED", now.minusDays(5), activeCaretaker,
								"Submitted fan replacement request.", "3200.00", null, RepairPriority.LOW, RepairCategory.APPLIANCE),
						historyEntry("REJECTED", now.minusDays(4), landlord,
								"Quote is too high; please get a second quote under ₱1,800 or repair the existing motor.",
								"3200.00", null, RepairPriority.LOW, RepairCategory.APPLIANCE)
				));

		// 1 CANCELLED
		saveRepair(r302, RepairCategory.CLEANING, "Deep-clean hallway window screens.",
				RepairPriority.LOW, "450.00", null, RepairStatus.CANCELLED,
				today.minusDays(6), activeCaretaker, true, null, now.minusDays(6), null, null, null,
				"Handled internally during weekly general cleaning.", landlord, now.minusDays(5),
				null, null, null, null, null, null, 0,
				List.of(historyEntry("CANCELLED", now.minusDays(5), landlord,
						"Handled internally during weekly general cleaning.",
						"450.00", null, RepairPriority.LOW, RepairCategory.CLEANING)));

		// 6. Blocklist Entries (3 ACTIVE, 1 LIFTED, 1 EXPIRED)
		BlocklistEntry blJuan = saveBlocklist("Juan Dela Cruz", "09171234567", BlocklistReasonCategory.THEFT,
				"Caught taking parcels from the ground-floor delivery shelf.", true, null,
				BlocklistStatus.ACTIVE, landlord, null, null, null);

		BlocklistEntry blRoberto = saveBlocklist("Roberto Mendoza Jr.", "09185551234", BlocklistReasonCategory.HARASSMENT,
				"Verbal altercation and harassment of staff at front gate.", false, today.plusDays(60),
				BlocklistStatus.ACTIVE, landlord, null, null, null);

		BlocklistEntry blCarla = saveBlocklist("Carla Villanueva", null, BlocklistReasonCategory.DISTURBANCE,
				"Repeated late-night corridor disturbance after warnings.", true, null,
				BlocklistStatus.ACTIVE, activeCaretaker, null, null, null);

		BlocklistEntry blLifted = saveBlocklist("Erwin Pascual", "09193341122", BlocklistReasonCategory.UNPAID_DEBT,
				"Left unpaid utility balance from prior stay.", true, null,
				BlocklistStatus.LIFTED, landlord, landlord, now.minusDays(10),
				"Settled previous balance in full with Landlord.");

		saveBlocklist("Lester Tolentino", "09274452211", BlocklistReasonCategory.DISTURBANCE,
				"30-day temporary ban for smoking inside hallway.", false, today.minusDays(15),
				BlocklistStatus.EXPIRED, landlord, null, null, null);

		// 7. Visitor Logs (2 currently inside today, 1 open from yesterday, completed, denied today/earlier, warning-acknowledged)
		LocalDateTime todayStart = today.atStartOfDay();
		LocalDateTime insideTime1 = now.minusHours(2).isBefore(todayStart) ? todayStart.plusMinutes(15) : now.minusHours(2);
		LocalDateTime insideTime2 = now.minusMinutes(45).isBefore(todayStart) ? todayStart.plusMinutes(5) : now.minusMinutes(45);

		// 2 currently inside today
		saveVisitor("Angela Marie Cruz", "09176123344", "Delivering home-cooked food", t101, 0, true,
				insideTime1, null, activeCaretaker, VisitorEntryStatus.ALLOWED, BlocklistMatchType.NONE,
				null, null, false, null);

		saveVisitor("Patrick Ian Gomez", "09176123355", "Group project study session", t202a, 1, true,
				insideTime2, null, activeCaretaker, VisitorEntryStatus.ALLOWED, BlocklistMatchType.NONE,
				null, null, false, null);

		// 1 open visit from YESTERDAY (flaggedPreviousDay = true!)
		saveVisitor("Dennis Kyle Villanueva", "09176123366", "Dropped off luggage and stayed late", t103a, 0, true,
				today.minusDays(1).atTime(19, 30), null, activeCaretaker, VisitorEntryStatus.ALLOWED,
				BlocklistMatchType.NONE, null, null, false, null);

		// Completed visits
		saveVisitor("Shiela Mae Ramos", "09176123377", "Family visit", t203, 1, true,
				today.minusDays(1).atTime(14, 0), today.minusDays(1).atTime(16, 45), activeCaretaker,
				VisitorEntryStatus.ALLOWED, BlocklistMatchType.NONE, null, null, false, null);

		// Allowed visit with warningAcknowledged = true (near-match to Roberto Mendoza Jr.)
		saveVisitor("Roberto Mendoz", "09185559876", "Parcel pickup from tenant", t301, 0, true,
				today.minusDays(2).atTime(10, 15), today.minusDays(2).atTime(10, 45), activeCaretaker,
				VisitorEntryStatus.ALLOWED, BlocklistMatchType.SIMILAR_NAME, blRoberto, null, true,
				"Possible match with blocklist entry Roberto Mendoza Jr.; ID verified by caretaker as different person.");

		// Denied TODAY by EXACT_PHONE (Juan Dela Cruz)
		LocalDateTime deniedTime1 = now.minusHours(1).isBefore(todayStart) ? todayStart.plusMinutes(10) : now.minusHours(1);
		saveVisitor("John Cruz", "09171234567", "Looking for friend in room 102", t102, 0, false,
				deniedTime1, null, activeCaretaker, VisitorEntryStatus.DENIED, BlocklistMatchType.EXACT_PHONE,
				blJuan, "This number is on the blocklist as Juan Dela Cruz. Entry denied.", false, null);

		// Denied TODAY by EXACT_NAME (Carla Villanueva with different phone)
		LocalDateTime deniedTime2 = now.minusMinutes(25).isBefore(todayStart) ? todayStart.plusMinutes(20) : now.minusMinutes(25);
		saveVisitor("Villanueva, Carla", "09178829911", "Visiting tenant", t201, 0, false,
				deniedTime2, null, activeCaretaker, VisitorEntryStatus.DENIED, BlocklistMatchType.EXACT_NAME,
				blCarla, "This name matches Carla Villanueva on the blocklist. Entry denied.", false, null);

		// Earlier denied visit (Roberto Mendoza Jr.)
		saveVisitor("Roberto Mendoza Jr.", "09185551234", "Demanding to enter room 103", t103b, 0, false,
				today.minusDays(3).atTime(18, 10), null, activeCaretaker, VisitorEntryStatus.DENIED,
				BlocklistMatchType.EXACT_PHONE, blRoberto,
				"This number is on the blocklist as Roberto Mendoza Jr.. Entry denied.", false, null);

		// 8. Initial Audit Logs across sensitive actions
		saveAudit(landlord, AuditAction.USER_CREATE, AuditEntityType.USER, activeCaretaker.getId(),
				"Created Caretaker account for Elena Bautista (caretaker@rizwill.ph)",
				null, Map.of("fullName", activeCaretaker.getFullName(), "email", activeCaretaker.getEmail(), "role", "CARETAKER", "active", true),
				nowInstant.minus(14, ChronoUnit.DAYS));

		saveAudit(landlord, AuditAction.USER_DISABLE, AuditEntityType.USER, disabledCaretaker.getId(),
				"Disabled Caretaker account Marco Villanueva (disabled.caretaker@rizwill.ph)",
				Map.of("active", true), Map.of("active", false),
				nowInstant.minus(11, ChronoUnit.DAYS));

		saveAudit(landlord, AuditAction.USER_CREATE, AuditEntityType.USER, tempCaretaker.getId(),
				"Created Caretaker account for Jessa Mae Ramos (new.caretaker@rizwill.ph)",
				null, Map.of("fullName", tempCaretaker.getFullName(), "email", tempCaretaker.getEmail(), "mustChangePassword", true),
				nowInstant.minus(5, ChronoUnit.DAYS));

		saveAudit(landlord, AuditAction.BLOCKLIST_LIFT, AuditEntityType.BLOCKLIST, blLifted.getId(),
				"Lifted blocklist entry for Erwin Pascual",
				Map.of("status", "ACTIVE"), Map.of("status", "LIFTED", "liftReason", blLifted.getLiftReason()),
				nowInstant.minus(10, ChronoUnit.DAYS));

		saveAudit(landlord, AuditAction.BILL_VOID, AuditEntityType.BILL, bVoided.getId(),
				"Voided bill #" + bVoided.getId() + " for Clarissa Ocampo (" + prevMonthStr + ")",
				Map.of("status", "PARTIAL", "paidAmount", "2000.00"),
				Map.of("status", "VOIDED", "voidReason", bVoided.getVoidReason(),
						"voidPaymentHandlingNote", bVoided.getVoidPaymentHandlingNote()),
				nowInstant.minus(3, ChronoUnit.DAYS));

		saveAudit(landlord, AuditAction.REPAIR_APPROVE, AuditEntityType.REPAIR, null,
				"Approved AC repair request for Room 203 (₱1,200.00)",
				Map.of("status", "PENDING_APPROVAL"), Map.of("status", "APPROVED"),
				nowInstant.minus(3, ChronoUnit.DAYS));

		log.info("Seeded Rizwill Apartelle demo dataset (12 rooms, 18 tenants, bills, payments, repairs, blocklist, visitors, audit logs).");
	}

	private User createUserIfMissing(String fullName, String email, String rawPassword, boolean active, boolean mustChange) {
		return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
			User u = new User();
			u.setFullName(fullName);
			u.setEmail(email);
			u.setPasswordHash(passwordEncoder.encode(rawPassword));
			u.setRole(Role.CARETAKER);
			u.setActive(active);
			u.setMustChangePassword(mustChange);
			return userRepository.save(u);
		});
	}

	private Room saveRoom(String number, RoomType type, int capacity, String rate, RoomStatus status, String notes) {
		Room room = new Room();
		room.setRoomNumber(number);
		room.setNormalizedRoomNumber(RoomService.normalizeRoomNumber(number));
		room.setType(type);
		room.setCapacity(capacity);
		room.setMonthlyRate(MoneyUtils.scale(new BigDecimal(rate)));
		room.setStatus(status);
		room.setNotes(notes);
		return roomRepository.save(room);
	}

	private Tenant saveTenant(
			String fullName, String contact, String emergencyName, String emergencyPhone,
			LocalDate moveIn, LocalDate moveOut, TenantStatus status, Room room
	) {
		Tenant t = new Tenant();
		t.setFullName(fullName);
		t.setNormalizedName(NameNormalizer.normalize(fullName));
		t.setContactNumber(contact);
		t.setEmergencyContactName(emergencyName);
		t.setEmergencyContactNumber(emergencyPhone);
		t.setMoveInDate(moveIn);
		t.setMoveOutDate(moveOut);
		t.setStatus(status);
		t.setRoom(room);
		return tenantRepository.save(t);
	}

	private Bill saveBill(
			Tenant tenant, Room room, String billingMonth,
			String rent, String utilities, String other, String otherDesc,
			LocalDate dueDate, BillStatus status, String paid, String balance,
			String notes, User createdBy, String voidReason, String voidHandlingNote,
			Instant voidedAt, User voidedBy
	) {
		BigDecimal rentDec = MoneyUtils.scale(new BigDecimal(rent));
		BigDecimal utilDec = MoneyUtils.scale(new BigDecimal(utilities));
		BigDecimal otherDec = MoneyUtils.scale(new BigDecimal(other));
		BigDecimal totalDec = MoneyUtils.scale(rentDec.add(utilDec).add(otherDec));

		Bill b = new Bill();
		b.setTenant(tenant);
		b.setRoom(room);
		b.setBillingMonth(billingMonth);
		b.setRentAmount(rentDec);
		b.setUtilitiesAmount(utilDec);
		b.setOtherChargesAmount(otherDec);
		b.setOtherChargesDescription(otherDesc);
		b.setTotalAmount(totalDec);
		b.setPaidAmount(MoneyUtils.scale(new BigDecimal(paid)));
		b.setBalanceAmount(MoneyUtils.scale(new BigDecimal(balance)));
		b.setDueDate(dueDate);
		b.setNotes(notes);
		b.setStatus(status);
		b.setCreatedBy(createdBy);
		b.setVoidReason(voidReason);
		b.setVoidPaymentHandlingNote(voidHandlingNote);
		b.setVoidedAt(voidedAt);
		b.setVoidedBy(voidedBy);
		return billRepository.save(b);
	}

	private Payment savePayment(
			String receiptNumber, Bill bill, Tenant tenant, String amount, PaymentMethod method,
			String ref, String normRef, LocalDate date, String notes, User recordedBy
	) {
		Payment p = new Payment();
		p.setReceiptNumber(receiptNumber);
		p.setBill(bill);
		p.setTenant(tenant);
		p.setAmount(MoneyUtils.scale(new BigDecimal(amount)));
		p.setMethod(method);
		p.setReferenceNumber(ref);
		p.setNormalizedReferenceNumber(normRef);
		p.setPaymentDate(date);
		p.setNotes(notes);
		p.setRecordedBy(recordedBy);
		return paymentRepository.save(p);
	}

	private static RepairHistoryEntry historyEntry(
			String event, LocalDateTime timestamp, User actor, String note,
			String estCost, String actCost, RepairPriority priority, RepairCategory category
	) {
		return new RepairHistoryEntry(
				event,
				timestamp.toString(),
				actor != null ? actor.getId() : null,
				actor != null ? actor.getFullName() : null,
				actor != null ? actor.getRole().name() : null,
				note,
				estCost != null ? MoneyUtils.scale(new BigDecimal(estCost)) : null,
				actCost != null ? MoneyUtils.scale(new BigDecimal(actCost)) : null,
				priority != null ? priority.name() : null,
				category != null ? category.name() : null
		);
	}

	private RepairRequest saveRepair(
			Room room, RepairCategory category, String description, RepairPriority priority,
			String estCost, String actCost, RepairStatus status, LocalDate reportedDate,
			User reportedBy, boolean autoApproved, User approvedBy, LocalDateTime approvedAt,
			String rejectionReason, User rejectedBy, LocalDateTime rejectedAt,
			String cancelReason, User cancelledBy, LocalDateTime cancelledAt,
			String repairerName, String repairerContact, LocalDateTime dispatchedAt,
			LocalDate resolvedDate, User completedBy, LocalDateTime completedAt,
			int resubmissionCount, List<RepairHistoryEntry> history
	) {
		RepairRequest r = new RepairRequest();
		r.setRoom(room);
		r.setCategory(category);
		r.setDescription(description);
		r.setPriority(priority);
		r.setEstimatedCost(MoneyUtils.scale(new BigDecimal(estCost)));
		r.setActualCost(actCost != null ? MoneyUtils.scale(new BigDecimal(actCost)) : null);
		r.setStatus(status);
		r.setReportedDate(reportedDate);
		r.setReportedBy(reportedBy);
		r.setAutoApproved(autoApproved);
		r.setApprovedBy(approvedBy);
		r.setApprovedAt(approvedAt);
		r.setRejectionReason(rejectionReason);
		r.setRejectedBy(rejectedBy);
		r.setRejectedAt(rejectedAt);
		r.setCancelReason(cancelReason);
		r.setCancelledBy(cancelledBy);
		r.setCancelledAt(cancelledAt);
		r.setRepairerName(repairerName);
		r.setRepairerContact(repairerContact);
		r.setDispatchedAt(dispatchedAt);
		r.setResolvedDate(resolvedDate);
		r.setCompletedBy(completedBy);
		r.setCompletedAt(completedAt);
		r.setResubmissionCount(resubmissionCount);
		r.setHistoryJson(objectMapper.writeValueAsString(history));
		return repairRepository.save(r);
	}

	private BlocklistEntry saveBlocklist(
			String fullName, String contact, BlocklistReasonCategory category, String reason,
			boolean permanent, LocalDate expiresAt, BlocklistStatus status, User createdBy,
			User liftedBy, LocalDateTime liftedAt, String liftReason
	) {
		BlocklistEntry b = new BlocklistEntry();
		b.setFullName(fullName);
		b.setNormalizedName(NameNormalizer.normalize(fullName));
		b.setContactNumber(contact);
		b.setReasonCategory(category);
		b.setReason(reason);
		b.setPermanent(permanent);
		b.setExpiresAt(expiresAt);
		b.setStatus(status);
		b.setCreatedBy(createdBy);
		b.setLiftedBy(liftedBy);
		b.setLiftedAt(liftedAt);
		b.setLiftReason(liftReason);
		return blocklistRepository.save(b);
	}

	private VisitorLog saveVisitor(
			String name, String contact, String purpose, Tenant tenant, int companions, boolean hostConfirmed,
			LocalDateTime timeIn, LocalDateTime timeOut, User recordedBy, VisitorEntryStatus status,
			BlocklistMatchType matchType, BlocklistEntry matchedEntry, String denialReason,
			boolean warningAck, String warningDetails
	) {
		VisitorLog v = new VisitorLog();
		v.setVisitorName(name);
		v.setNormalizedName(NameNormalizer.normalize(name));
		v.setContactNumber(contact);
		v.setPurpose(purpose);
		v.setTenant(tenant);
		v.setRoomNumberSnapshot(tenant.getRoom() != null ? tenant.getRoom().getRoomNumber() : null);
		v.setRoomStatusSnapshot(tenant.getRoom() != null ? tenant.getRoom().getStatus() : null);
		v.setCompanionCount(companions);
		v.setHostConfirmed(hostConfirmed);
		v.setTimeIn(timeIn);
		v.setTimeOut(timeOut);
		v.setRecordedBy(recordedBy);
		v.setStatus(status);
		v.setMatchType(matchType);
		v.setMatchedBlocklistEntry(matchedEntry);
		v.setDenialReason(denialReason);
		v.setWarningAcknowledged(warningAck);
		v.setWarningDetails(warningDetails);
		return visitorLogRepository.save(v);
	}

	private void saveAudit(
			User actor, AuditAction action, AuditEntityType entityType, Long entityId,
			String description, Object oldValues, Object newValues, Instant createdAt
	) {
		String oldJson = oldValues != null ? objectMapper.writeValueAsString(oldValues) : null;
		String newJson = newValues != null ? objectMapper.writeValueAsString(newValues) : null;
		AuditLog entry = new AuditLog(
				actor,
				actor.getFullName(),
				actor.getRole(),
				action,
				entityType,
				entityId,
				description,
				oldJson,
				newJson,
				createdAt
		);
		auditLogRepository.save(entry);
	}
}
