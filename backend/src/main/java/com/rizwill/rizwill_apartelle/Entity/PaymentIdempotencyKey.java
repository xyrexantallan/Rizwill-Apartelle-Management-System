package com.rizwill.rizwill_apartelle.Entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(
		name = "payment_idempotency_keys",
		indexes = {
				@Index(name = "idx_payment_idem_payment_id", columnList = "payment_id")
		}
)
public class PaymentIdempotencyKey {

	@Id
	@Column(name = "idempotency_key", nullable = false, length = 128)
	private String idempotencyKey;

	@Column(name = "payment_id", nullable = false)
	private Long paymentId;

	@Column(name = "bill_id", nullable = false)
	private Long billId;

	@Column(name = "actor_id", nullable = false)
	private Long actorId;

	@Column(name = "request_hash", nullable = false, length = 64)
	private String requestHash;

	@Column(name = "created_at", nullable = false, updatable = false)
	private LocalDateTime createdAt;

	public PaymentIdempotencyKey() {
	}

	public PaymentIdempotencyKey(
			String idempotencyKey,
			Long paymentId,
			Long billId,
			Long actorId,
			String requestHash,
			LocalDateTime createdAt
	) {
		this.idempotencyKey = idempotencyKey;
		this.paymentId = paymentId;
		this.billId = billId;
		this.actorId = actorId;
		this.requestHash = requestHash;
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

	public Long getBillId() {
		return billId;
	}

	public void setBillId(Long billId) {
		this.billId = billId;
	}

	public Long getActorId() {
		return actorId;
	}

	public void setActorId(Long actorId) {
		this.actorId = actorId;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public void setRequestHash(String requestHash) {
		this.requestHash = requestHash;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}
}
