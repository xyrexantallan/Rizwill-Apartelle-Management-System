package com.rizwill.rizwill_apartelle.Entity;

public enum RepairCategory {
	PLUMBING("Plumbing"),
	ELECTRICAL("Electrical"),
	CARPENTRY("Carpentry"),
	APPLIANCE("Appliance"),
	LOCK_KEY("Lock & Key"),
	PAINTING_WALLS("Painting & Walls"),
	PEST_CONTROL("Pest Control"),
	CLEANING("Cleaning"),
	OTHER("Other");

	private final String displayName;

	RepairCategory(String displayName) {
		this.displayName = displayName;
	}

	public String getDisplayName() {
		return displayName;
	}
}
