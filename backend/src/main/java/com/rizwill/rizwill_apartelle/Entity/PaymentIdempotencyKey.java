package com.rizwill.rizwill_apartelle.Entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "payment_idempotency_keys")
public class PaymentIdempotencyKey {

	@Id
	@Column(name = "idempotency_key", nullable = false, length = 128)
	private String idempotencyKey;

	@Column(name = "payment_id", nullable = false)
	private Long paymentId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	public PaymentIdempotencyKey() {
	}

	public PaymentIdempotencyKey(String idempotencyKey, Long paymentId, LocalDateTime createdAt) {
		this.idempotencyKey = idempotencyKey;
		this.paymentId = paymentId;
		this.createdAt = createdAt;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public void setIdempotencyKey(String idempotencyKey) {
		this.idempotencyKey = idempotencyKey;
	}

	public Long getPaymentId() {
		return paymentId;
	}

	public void setPaymentId(Long paymentId) {
		this.paymentId = paymentId;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
