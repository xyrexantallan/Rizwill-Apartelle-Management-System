package com.rizwill.rizwill_apartelle.Repository;

import com.rizwill.rizwill_apartelle.Entity.PaymentIdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentIdempotencyKeyRepository extends JpaRepository<PaymentIdempotencyKey, String> {

	void deleteByPaymentId(Long paymentId);
}
