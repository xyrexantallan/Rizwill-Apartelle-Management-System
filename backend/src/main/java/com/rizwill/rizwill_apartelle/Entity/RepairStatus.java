package com.rizwill.rizwill_apartelle.Entity;

import java.util.List;

public enum RepairStatus {
	PENDING_APPROVAL,
	APPROVED,
	REJECTED,
	IN_PROGRESS,
	DONE,
	CANCELLED;

	public static final List<RepairStatus> OPEN_STATUSES = List.of(
			PENDING_APPROVAL,
			APPROVED,
			IN_PROGRESS
	);

	public boolean isOpen() {
		return this == PENDING_APPROVAL || this == APPROVED || this == IN_PROGRESS;
	}
}
