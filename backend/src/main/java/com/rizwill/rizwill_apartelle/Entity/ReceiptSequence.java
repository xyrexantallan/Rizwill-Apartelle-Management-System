package com.rizwill.rizwill_apartelle.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "receipt_sequences")
public class ReceiptSequence {

	@Id
	@Column(name = "year_month_key", nullable = false, length = 6)
	private String yearMonthKey;

	@Column(name = "last_sequence", nullable = false)
	private int lastSequence = 0;

	public ReceiptSequence() {
	}

	public ReceiptSequence(String yearMonthKey, int lastSequence) {
		this.yearMonthKey = yearMonthKey;
		this.lastSequence = lastSequence;
	}

	public String getYearMonthKey() {
		return yearMonthKey;
	}

	public void setYearMonthKey(String yearMonthKey) {
		this.yearMonthKey = yearMonthKey;
	}

	public int getLastSequence() {
		return lastSequence;
	}

	public void setLastSequence(int lastSequence) {
		this.lastSequence = lastSequence;
	}
}
