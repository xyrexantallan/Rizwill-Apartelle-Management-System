package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Dto.MonthlyIncomeSummary;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto.DashboardDeniedVisitorItem;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto.DashboardOverdueBillItem;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto.DashboardPendingRepairItem;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto.DashboardRoomItem;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto.DashboardVisitorInsideItem;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Repository.RepairRequestRepository;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Dto.RoomDto;
import com.rizwill.rizwill_apartelle.Dto.VisitorListDto;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto;

@Service
public class DashboardService {

	private final RoomService roomService;
	private final BillingSummaryService billingSummaryService;
	private final BillRepository billRepository;
	private final RepairRequestRepository repairRepository;
	private final VisitorService visitorService;
	private final Clock clock;

	public DashboardService(
			RoomService roomService,
			BillingSummaryService billingSummaryService,
			BillRepository billRepository,
			RepairRequestRepository repairRepository,
			VisitorService visitorService,
			Clock clock
	) {
		this.roomService = roomService;
		this.billingSummaryService = billingSummaryService;
		this.billRepository = billRepository;
		this.repairRepository = repairRepository;
		this.visitorService = visitorService;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public DashboardDto getDashboard() {
		LocalDate todayPh = LocalDate.now(clock);
		YearMonth currentYm = YearMonth.from(todayPh);

		// 1. Rooms sorted by roomNumber
		List<RoomDto> allRooms = roomService.listAllRooms();
		List<DashboardRoomItem> roomItems = allRooms.stream()
				.map(r -> new DashboardRoomItem(
						r.id(),
						r.roomNumber(),
						r.type(),
						r.capacity(),
						r.activeTenantCount(),
						r.status(),
						MoneyUtils.scale(r.monthlyRate())
				))
				.toList();

		long totalRoomCount = roomItems.size();
		long occupiedRoomCount = roomItems.stream().filter(r -> r.status() == RoomStatus.OCCUPIED).count();
		long availableRoomCount = roomItems.stream().filter(r -> r.status() == RoomStatus.AVAILABLE).count();
		long unavailableRoomCount = roomItems.stream().filter(r -> r.status() == RoomStatus.UNAVAILABLE).count();

		// 2. Monthly income summary
		MonthlyIncomeSummary monthlyIncome = billingSummaryService.getMonthlyIncomeSummary(currentYm);

		// 3. Overdue bills (oldest first)
		List<Bill> overdueBillEntities = billRepository.findOverdueBills(BillService.UNPAID_STATUSES, todayPh);
		List<DashboardOverdueBillItem> overdueBills = overdueBillEntities.stream()
				.map(b -> new DashboardOverdueBillItem(
						b.getId(),
						b.getTenant().getId(),
						b.getTenant().getFullName(),
						b.getTenant().getContactNumber(),
						b.getRoom().getRoomNumber(),
						b.getRoom().getStatus(),
						b.getBillingMonth(),
						Math.max(0L, ChronoUnit.DAYS.between(b.getDueDate(), todayPh)),
						MoneyUtils.scale(b.getBalanceAmount())
				))
				.toList();

		long overdueBillCount = overdueBills.size();
		BigDecimal totalOverdueAmount = MoneyUtils.scale(
				overdueBills.stream()
						.map(DashboardOverdueBillItem::balanceAmount)
						.reduce(BigDecimal.ZERO, BigDecimal::add)
		);

		// 4. Pending repair approvals (urgent first, then oldest first)
		List<RepairRequest> pendingEntities = repairRepository.findPendingApprovalsOrdered();
		List<DashboardPendingRepairItem> pendingApprovals = pendingEntities.stream()
				.map(r -> new DashboardPendingRepairItem(
						r.getId(),
						r.getRoom().getId(),
						r.getRoom().getRoomNumber(),
						r.getRoom().getStatus(),
						r.getCategory(),
						r.getCategory().getDisplayName(),
						r.getPriority(),
						r.getDescription(),
						MoneyUtils.scale(r.getEstimatedCost()),
						r.getReportedDate(),
						r.getReportedBy() != null ? r.getReportedBy().getFullName() : null
				))
				.toList();

		long pendingApprovalsCount = pendingApprovals.size();
		long urgentPendingApprovalsCount = pendingApprovals.stream()
				.filter(r -> r.priority() == RepairPriority.URGENT)
				.count();

		// 5. Visitors currently inside (oldest inside first so previous-day flags show at top)
		List<VisitorListDto> insideDtos = visitorService.listVisitors(
				null,
				null,
				null,
				null,
				true,
				null,
				null,
				PageRequest.of(0, 50, Sort.by(Sort.Order.asc("timeIn"), Sort.Order.asc("id")))
		).content();

		List<DashboardVisitorInsideItem> visitorsCurrentlyInside = insideDtos.stream()
				.map(v -> new DashboardVisitorInsideItem(
						v.id(),
						v.visitorName(),
						v.contactNumber(),
						v.tenantName(),
						v.roomNumberSnapshot(),
						v.roomStatusSnapshot(),
						v.timeIn(),
						v.elapsedMinutes(),
						v.flaggedPreviousDay()
				))
				.toList();

		// 6. Denied visitors today (newest first)
		List<VisitorListDto> deniedDtos = visitorService.listVisitors(
				todayPh,
				todayPh,
				null,
				null,
				null,
				true,
				null,
				PageRequest.of(0, 50, Sort.by(Sort.Order.desc("timeIn"), Sort.Order.desc("id")))
		).content();

		List<DashboardDeniedVisitorItem> deniedVisitorsToday = deniedDtos.stream()
				.map(v -> new DashboardDeniedVisitorItem(
						v.id(),
						v.visitorName(),
						v.contactNumber(),
						v.tenantName(),
						v.roomNumberSnapshot(),
						v.matchType(),
						v.matchedBlocklistName(),
						v.denialReason(),
						v.timeIn()
				))
				.toList();

		return new DashboardDto(
				todayPh,
				currentYm.toString(),
				roomItems,
				totalRoomCount,
				occupiedRoomCount,
				availableRoomCount,
				unavailableRoomCount,
				monthlyIncome,
				overdueBills,
				overdueBillCount,
				totalOverdueAmount,
				pendingApprovals,
				pendingApprovalsCount,
				urgentPendingApprovalsCount,
				visitorsCurrentlyInside,
				deniedVisitorsToday
		);
	}
}
