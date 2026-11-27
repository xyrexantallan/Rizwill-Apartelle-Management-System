package com.rizwill.rizwill_apartelle.Entity;

public enum RepairPriority {
	URGENT(1),
	HIGH(2),
	MEDIUM(3),
	LOW(4);

	private final int sortOrder;

	RepairPriority(int sortOrder) {
		this.sortOrder = sortOrder;
	}

	public int getSortOrder() {
		return sortOrder;
	}
}
