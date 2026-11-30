package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.RoomType;
import com.rizwill.rizwill_apartelle.Entity.BlocklistMatchType;

public record DashboardDto(
		LocalDate asOfDate,
		String currentMonth,
		List<DashboardRoomItem> rooms,
		long totalRoomCount,
		long occupiedRoomCount,
		long availableRoomCount,
		long unavailableRoomCount,
		MonthlyIncomeSummary monthlyIncome,
		List<DashboardOverdueBillItem> overdueBills,
		long overdueBillCount,
		BigDecimal totalOverdueAmount,
		List<DashboardPendingRepairItem> pendingRepairApprovals,
		long pendingApprovalsCount,
		long urgentPendingApprovalsCount,
		List<DashboardVisitorInsideItem> visitorsCurrentlyInside,
		List<DashboardDeniedVisitorItem> deniedVisitorsToday
) {

	public record DashboardRoomItem(
			Long id,
			String roomNumber,
			RoomType type,
			int capacity,
			long activeTenantCount,
			RoomStatus status,
			BigDecimal monthlyRate
	) {
	}

	public record DashboardOverdueBillItem(
			Long billId,
			Long tenantId,
			String tenantName,
			String contactNumber,
			String roomNumber,
			RoomStatus roomStatus,
			String billingMonth,
			long daysOverdue,
			BigDecimal balanceAmount
	) {
	}

	public record DashboardPendingRepairItem(
			Long id,
			Long roomId,
			String roomNumber,
			RoomStatus roomStatus,
			RepairCategory category,
			String categoryLabel,
			RepairPriority priority,
			String description,
			BigDecimal estimatedCost,
			LocalDate reportedDate,
			String reportedByName
	) {
	}

	public record DashboardVisitorInsideItem(
			Long id,
			String visitorName,
			String maskedContactNumber,
			String tenantName,
			String roomNumber,
			RoomStatus roomStatus,
			LocalDateTime timeIn,
			Long elapsedMinutes,
			boolean flaggedPreviousDay
	) {
	}

	public record DashboardDeniedVisitorItem(
			Long id,
			String visitorName,
			String maskedContactNumber,
			String tenantName,
			String roomNumber,
			BlocklistMatchType matchType,
			String matchedBlocklistName,
			String denialReason,
			LocalDateTime timeIn
	) {
	}
}
