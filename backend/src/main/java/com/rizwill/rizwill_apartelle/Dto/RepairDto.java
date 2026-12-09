package com.rizwill.rizwill_apartelle.Dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.User;
import com.rizwill.rizwill_apartelle.Enum.RepairCategory;
import com.rizwill.rizwill_apartelle.Enum.RepairPriority;
import com.rizwill.rizwill_apartelle.Enum.RepairStatus;
import com.rizwill.rizwill_apartelle.Enum.RoomStatus;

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
		String repairerName,
		String repairerContact,
		LocalDate resolvedDate,
		String remarks
) {

	private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

	public static RepairDto from(RepairRequest repair) {
		Room room = repair.getRoom();
		User reportedBy = repair.getReportedBy();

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
				repair.getRepairerName(),
				repair.getRepairerContact(),
				repair.getResolvedDate(),
				repair.getRemarks()
		);
	}
}
