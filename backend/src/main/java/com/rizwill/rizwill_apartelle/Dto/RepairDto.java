package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Entity.RepairCategory;
import com.rizwill.rizwill_apartelle.Entity.RepairPriority;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Entity.RepairStatus;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.RoomStatus;
import com.rizwill.rizwill_apartelle.Entity.User;

public record RepairDto(
		Long id,
		Long roomId,
		String roomNumber,
		RoomStatus roomStatus,
		RepairCategory category,
		String categoryLabel,
		String description,
		RepairPriority priority,
		BigDecimal estimatedCost,
		BigDecimal actualCost,
		BigDecimal costVariance,
		BigDecimal costVariancePercent,
		RepairStatus status,
		LocalDate reportedDate,
		Long reportedById,
		String reportedByName,
		boolean autoApproved,
		Long approvedById,
		String approvedByName,
		LocalDateTime approvedAt,
		String rejectionReason,
		Long rejectedById,
		String rejectedByName,
		LocalDateTime rejectedAt,
		String cancelReason,
		Long cancelledById,
		String cancelledByName,
		LocalDateTime cancelledAt,
		String repairerName,
		String repairerContact,
		LocalDateTime dispatchedAt,
		LocalDate resolvedDate,
		Long completedById,
		String completedByName,
		LocalDateTime completedAt,
		int resubmissionCount,
		List<RepairHistoryEntry> history,
		Instant createdAt,
		Instant updatedAt
) {

	private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

	public static RepairDto from(RepairRequest repair, List<RepairHistoryEntry> history) {
		Room room = repair.getRoom();
		User reportedBy = repair.getReportedBy();
		User approvedBy = repair.getApprovedBy();
		User rejectedBy = repair.getRejectedBy();
		User cancelledBy = repair.getCancelledBy();
		User completedBy = repair.getCompletedBy();

		BigDecimal estimated = repair.getEstimatedCost() != null ? MoneyUtils.scale(repair.getEstimatedCost()) : null;
		BigDecimal actual = repair.getActualCost() != null ? MoneyUtils.scale(repair.getActualCost()) : null;

		BigDecimal variance = null;
		BigDecimal variancePercent = null;
		if (actual != null && estimated != null) {
			variance = MoneyUtils.scale(actual.subtract(estimated));
			if (estimated.compareTo(BigDecimal.ZERO) > 0) {
				variancePercent = variance
						.multiply(ONE_HUNDRED)
						.divide(estimated, 2, RoundingMode.HALF_UP);
			}
		}

		return new RepairDto(
				repair.getId(),
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				repair.getCategory(),
				repair.getCategory() != null ? repair.getCategory().getDisplayName() : null,
				repair.getDescription(),
				repair.getPriority(),
				estimated,
				actual,
				variance,
				variancePercent,
				repair.getStatus(),
				repair.getReportedDate(),
				reportedBy != null ? reportedBy.getId() : null,
				reportedBy != null ? reportedBy.getFullName() : null,
				repair.isAutoApproved(),
				approvedBy != null ? approvedBy.getId() : null,
				approvedBy != null ? approvedBy.getFullName() : null,
				repair.getApprovedAt(),
				repair.getRejectionReason(),
				rejectedBy != null ? rejectedBy.getId() : null,
				rejectedBy != null ? rejectedBy.getFullName() : null,
				repair.getRejectedAt(),
				repair.getCancelReason(),
				cancelledBy != null ? cancelledBy.getId() : null,
				cancelledBy != null ? cancelledBy.getFullName() : null,
				repair.getCancelledAt(),
				repair.getRepairerName(),
				repair.getRepairerContact(),
				repair.getDispatchedAt(),
				repair.getResolvedDate(),
				completedBy != null ? completedBy.getId() : null,
				completedBy != null ? completedBy.getFullName() : null,
				repair.getCompletedAt(),
				repair.getResubmissionCount(),
				history != null ? List.copyOf(history) : List.of(),
				repair.getCreatedAt(),
				repair.getUpdatedAt()
		);
	}
}
