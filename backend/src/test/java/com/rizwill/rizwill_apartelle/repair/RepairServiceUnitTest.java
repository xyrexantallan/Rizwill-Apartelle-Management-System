package com.rizwill.rizwill_apartelle.repair;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.RizwillApartelleApplication;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Service.AuditService;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Dto.CompleteRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.CreateRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.DispatchRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RejectRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.RepairDto;
import com.rizwill.rizwill_apartelle.Dto.RepairHistoryEntry;
import com.rizwill.rizwill_apartelle.Dto.ResubmitRepairRequest;
import com.rizwill.rizwill_apartelle.Dto.UpdateRepairRequest;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Repository.RoomRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Service.AppSettingService;
import com.rizwill.rizwill_apartelle.Entity.Role;
import com.rizwill.rizwill_apartelle.Entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Service.RepairService;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;

@ExtendWith(MockitoExtension.class)
class RepairServiceUnitTest {

	private static final Instant FIXED_INSTANT = Instant.parse("2026-04-15T02:00:00Z"); // 2026-04-15 10:00 Asia/Manila
	private static final LocalDate FIXED_TODAY = LocalDate.of(2026, 4, 15);

	@Mock
	private RepairRequestRepository repairRepository;

	@Mock
	private RoomRepository roomRepository;

	@Mock
	private AppSettingService appSettingService;

	@Mock
	private AuditService auditService;

	private RepairService repairService;
	private User landlord;
	private User caretaker;
	private Room vacantRoom;

	@BeforeEach
	void setUp() {
		ObjectMapper objectMapper = JsonMapper.builder().build();
		Clock fixedClock = Clock.fixed(FIXED_INSTANT, RizwillApartelleApplication.MANILA_ZONE);
		repairService = new RepairService(
				repairRepository,
				roomRepository,
				appSettingService,
				auditService,
				objectMapper,
				fixedClock
		);

		landlord = new User();
		ReflectionTestUtils.setField(landlord, "id", 1L);
		landlord.setFullName("Rizwill Landlord");
		landlord.setEmail("landlord@test.local");
		landlord.setRole(Role.LANDLORD);

		caretaker = new User();
		ReflectionTestUtils.setField(caretaker, "id", 2L);
		caretaker.setFullName("Rizwill Caretaker");
		caretaker.setEmail("caretaker@test.local");
		caretaker.setRole(Role.CARETAKER);

		vacantRoom = new Room();
		ReflectionTestUtils.setField(vacantRoom, "id", 10L);
		vacantRoom.setRoomNumber("101");
		vacantRoom.setNormalizedRoomNumber("101");
		vacantRoom.setType(RoomType.SINGLE);
		vacantRoom.setCapacity(1);
		vacantRoom.setMonthlyRate(new BigDecimal("4500.00"));
		vacantRoom.setStatus(RoomStatus.AVAILABLE);
	}

	@Test
	void createAutoApprovesAtExactThresholdAndQueuesAboveThreshold() {
		when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(vacantRoom));
		when(repairRepository.existsByRoomIdAndCategoryAndStatusIn(eq(10L), any(), eq(RepairStatus.OPEN_STATUSES)))
				.thenReturn(false);
		when(appSettingService.getRepairAutoApproveLimit()).thenReturn(new BigDecimal("500.00"));
		when(repairRepository.save(any(RepairRequest.class))).thenAnswer(inv -> {
			RepairRequest r = inv.getArgument(0);
			ReflectionTestUtils.setField(r, "id", 100L);
			return r;
		});

		// Exactly 500.00 -> auto-approved
		RepairDto atLimit = repairService.createRepair(
				new CreateRepairRequest(10L, RepairCategory.PLUMBING, "Leaking faucet washer", RepairPriority.MEDIUM,
						new BigDecimal("500.00"), null),
				caretaker
		);
		assertThat(atLimit.status()).isEqualTo(RepairStatus.APPROVED);
		assertThat(atLimit.autoApproved()).isTrue();
		assertThat(atLimit.approvedAt()).isNotNull();
		assertThat(atLimit.reportedDate()).isEqualTo(FIXED_TODAY);
		assertThat(atLimit.history()).extracting(RepairHistoryEntry::event).containsExactly("CREATED", "AUTO_APPROVED");

		// 500.01 -> pending approval
		RepairDto aboveLimit = repairService.createRepair(
				new CreateRepairRequest(10L, RepairCategory.ELECTRICAL, "Replace breaker panel", RepairPriority.URGENT,
						new BigDecimal("500.01"), FIXED_TODAY.minusDays(1)),
				caretaker
		);
		assertThat(aboveLimit.status()).isEqualTo(RepairStatus.PENDING_APPROVAL);
		assertThat(aboveLimit.autoApproved()).isFalse();
		assertThat(aboveLimit.approvedAt()).isNull();
		assertThat(aboveLimit.history()).extracting(RepairHistoryEntry::event).containsExactly("CREATED");
	}

	@Test
	void updatePendingRepairReChecksAutoApproveLimit() {
		RepairRequest existing = buildRepair(50L, RepairStatus.PENDING_APPROVAL, new BigDecimal("850.00"), FIXED_TODAY);
		when(repairRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(existing));
		when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(vacantRoom));
		when(repairRepository.existsByRoomIdAndCategoryAndStatusInAndIdNot(
				10L, RepairCategory.PLUMBING, RepairStatus.OPEN_STATUSES, 50L)).thenReturn(false);
		when(appSettingService.getRepairAutoApproveLimit()).thenReturn(new BigDecimal("500.00"));
		when(repairRepository.save(any(RepairRequest.class))).thenAnswer(inv -> inv.getArgument(0));

		RepairDto updated = repairService.updateRepair(
				50L,
				new UpdateRepairRequest(10L, RepairCategory.PLUMBING, "Cheaper quote found", RepairPriority.HIGH,
						new BigDecimal("450.00"), FIXED_TODAY),
				caretaker
		);
		assertThat(updated.status()).isEqualTo(RepairStatus.APPROVED);
		assertThat(updated.autoApproved()).isTrue();
		assertThat(updated.approvedAt()).isNotNull();
		assertThat(updated.history()).extracting(RepairHistoryEntry::event).contains("EDITED", "AUTO_APPROVED");
	}

	@Test
	void caretakerOverrunAboveTwentyPercentDeniedButExactTwentyPercentAndLandlordAllowed() {
		RepairRequest inProgress = buildRepair(60L, RepairStatus.IN_PROGRESS, new BigDecimal("1000.00"), FIXED_TODAY.minusDays(2));
		when(repairRepository.findByIdForUpdate(60L)).thenReturn(Optional.of(inProgress));
		when(repairRepository.save(any(RepairRequest.class))).thenAnswer(inv -> inv.getArgument(0));

		// Caretaker at 1200.01 (> 20% over 1000.00) -> DENIED 403
		assertThatThrownBy(() -> repairService.completeRepair(
				60L,
				new CompleteRepairRequest(new BigDecimal("1200.01"), FIXED_TODAY),
				caretaker
		))
				.isInstanceOf(BusinessRuleException.class)
				.satisfies(ex -> {
					BusinessRuleException bre = (BusinessRuleException) ex;
					assertThat(bre.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(bre.getMessage()).isEqualTo(
							"Actual cost exceeds the estimate by more than 20%. Only the Landlord can complete this repair.");
				});

		// Caretaker at exact 1200.00 (== 20% over 1000.00) -> ALLOWED
		RepairDto doneByCaretaker = repairService.completeRepair(
				60L,
				new CompleteRepairRequest(new BigDecimal("1200.00"), FIXED_TODAY),
				caretaker
		);
		assertThat(doneByCaretaker.status()).isEqualTo(RepairStatus.DONE);
		assertThat(doneByCaretaker.costVariance()).isEqualByComparingTo("200.00");
		assertThat(doneByCaretaker.costVariancePercent()).isEqualByComparingTo("20.00");

		// Landlord at 1500.00 (+50% over 1000.00) -> ALLOWED
		RepairRequest anotherInProgress = buildRepair(61L, RepairStatus.IN_PROGRESS, new BigDecimal("1000.00"), FIXED_TODAY.minusDays(1));
		when(repairRepository.findByIdForUpdate(61L)).thenReturn(Optional.of(anotherInProgress));

		RepairDto doneByLandlord = repairService.completeRepair(
				61L,
				new CompleteRepairRequest(new BigDecimal("1500.00"), FIXED_TODAY),
				landlord
		);
		assertThat(doneByLandlord.status()).isEqualTo(RepairStatus.DONE);
		assertThat(doneByLandlord.costVariance()).isEqualByComparingTo("500.00");
		assertThat(doneByLandlord.costVariancePercent()).isEqualByComparingTo("50.00");
	}

	@Test
	void completeRepairRejectsResolvedDateBeforeReportedDateOrInFuture() {
		RepairRequest inProgress = buildRepair(70L, RepairStatus.IN_PROGRESS, new BigDecimal("400.00"), LocalDate.of(2026, 4, 10));
		when(repairRepository.findByIdForUpdate(70L)).thenReturn(Optional.of(inProgress));

		assertThatThrownBy(() -> repairService.completeRepair(
				70L,
				new CompleteRepairRequest(new BigDecimal("400.00"), LocalDate.of(2026, 4, 9)),
				landlord
		))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("earlier than the reported date");

		assertThatThrownBy(() -> repairService.completeRepair(
				70L,
				new CompleteRepairRequest(new BigDecimal("400.00"), FIXED_TODAY.plusDays(1)),
				landlord
		))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("in the future");
	}

	@Test
	void rejectAndResubmitPreservesPriorRejectionHistoryAndWritesAudit() {
		RepairRequest pending = buildRepair(80L, RepairStatus.PENDING_APPROVAL, new BigDecimal("1200.00"), FIXED_TODAY);
		when(repairRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(pending));
		when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(vacantRoom));
		when(repairRepository.save(any(RepairRequest.class))).thenAnswer(inv -> inv.getArgument(0));
		when(repairRepository.existsByRoomIdAndCategoryAndStatusInAndIdNot(
				10L, RepairCategory.PLUMBING, RepairStatus.OPEN_STATUSES, 80L)).thenReturn(false);

		RepairDto rejected = repairService.rejectRepair(80L, new RejectRepairRequest("Get a second quotation first"), landlord);
		assertThat(rejected.status()).isEqualTo(RepairStatus.REJECTED);
		assertThat(rejected.rejectionReason()).isEqualTo("Get a second quotation first");
		verify(auditService).record(
				eq(landlord), eq(AuditAction.REPAIR_REJECT), eq(AuditEntityType.REPAIR), eq(80L), any(), any(), any());

		RepairDto resubmitted = repairService.resubmitRepair(
				80L,
				new ResubmitRepairRequest(null, null, "Attached second quote from Mang Tony", RepairPriority.HIGH,
						new BigDecimal("750.00"), null),
				caretaker
		);
		assertThat(resubmitted.status()).isEqualTo(RepairStatus.PENDING_APPROVAL);
		assertThat(resubmitted.resubmissionCount()).isEqualTo(1);
		assertThat(resubmitted.history()).extracting(RepairHistoryEntry::event).contains("REJECTED", "RESUBMITTED");
		assertThat(resubmitted.history()).anySatisfy(entry -> {
			assertThat(entry.event()).isEqualTo("REJECTED");
			assertThat(entry.note()).isEqualTo("Get a second quotation first");
		});
	}

	@Test
	void dispatchValidatesStatusAndPhoneNormalizer() {
		RepairRequest pending = buildRepair(90L, RepairStatus.PENDING_APPROVAL, new BigDecimal("800.00"), FIXED_TODAY);
		when(repairRepository.findByIdForUpdate(90L)).thenReturn(Optional.of(pending));

		assertThatThrownBy(() -> repairService.dispatchRepair(
				90L,
				new DispatchRepairRequest("Mang Juan", "09174528831"),
				caretaker
		))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("Only approved repair requests can be dispatched");

		RepairRequest approved = buildRepair(91L, RepairStatus.APPROVED, new BigDecimal("400.00"), FIXED_TODAY);
		when(repairRepository.findByIdForUpdate(91L)).thenReturn(Optional.of(approved));

		assertThatThrownBy(() -> repairService.dispatchRepair(
				91L,
				new DispatchRepairRequest("Mang Juan", "09123456789"),
				caretaker
		))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("invalid or placeholder");

		assertThatThrownBy(() -> repairService.dispatchRepair(
				91L,
				new DispatchRepairRequest("12345", "09174528831"),
				caretaker
		))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("contain letters");
	}

	private RepairRequest buildRepair(Long id, RepairStatus status, BigDecimal estimatedCost, LocalDate reportedDate) {
		RepairRequest r = new RepairRequest();
		ReflectionTestUtils.setField(r, "id", id);
		r.setRoom(vacantRoom);
		r.setCategory(RepairCategory.PLUMBING);
		r.setDescription("Leaking pipe");
		r.setPriority(RepairPriority.MEDIUM);
		r.setEstimatedCost(estimatedCost);
		r.setStatus(status);
		r.setReportedDate(reportedDate);
		r.setReportedBy(caretaker);
		r.setCreatedAt(FIXED_INSTANT);
		r.setUpdatedAt(FIXED_INSTANT);
		return r;
	}
}
