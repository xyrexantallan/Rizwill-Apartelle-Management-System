package com.rizwill.rizwill_apartelle.billing;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import com.rizwill.rizwill_apartelle.Common.ReferenceNumberValidator;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.PaymentMethod;
import com.rizwill.rizwill_apartelle.Service.BillService;
import com.rizwill.rizwill_apartelle.Service.PaymentService;

class BillingUnitTest {

	@Test
	void normalizeReferenceStripsAllWhitespaceAndHyphensAndUppercases() {
		assertThat(PaymentService.normalizeReference("  gcash 1234-5678  ")).isEqualTo("GCASH12345678");
		assertThat(PaymentService.normalizeReference("ref\t001\n 99")).isEqualTo("REF00199");
		assertThat(PaymentService.normalizeReference("BPI-2026-441098")).isEqualTo("BPI2026441098");
		assertThat(PaymentService.normalizeReference("   ")).isNull();
		assertThat(PaymentService.normalizeReference(null)).isNull();
	}

	@Test
	void referenceNumberValidatorEnforcesPhGcashAndBankFormatsAndRejectsFakePatterns() {
		// CASH always clears reference numbers cleanly
		var cashRes = ReferenceNumberValidator.validate(PaymentMethod.CASH, "stale-ref-123");
		assertThat(cashRes.valid()).isTrue();
		assertThat(cashRes.displayReference()).isNull();
		assertThat(cashRes.normalizedReference()).isNull();

		// GCash with spaces auto-strips spaces in both displayReference and normalizedReference
		var gcashSpaced = ReferenceNumberValidator.validate(PaymentMethod.GCASH, " 6028 871 884223 ");
		assertThat(gcashSpaced.valid()).isTrue();
		assertThat(gcashSpaced.displayReference()).isEqualTo("6028871884223");
		assertThat(gcashSpaced.normalizedReference()).isEqualTo("6028871884223");

		// Supports GCash alphanumeric, InstaPay 16-24, PESONet 16-35, and 9-16 Bank Transfer refs
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "GC884210935A").valid()).isTrue();
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "884210935").valid()).isTrue();
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "INST2026041509887766").valid()).isTrue();
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "20260415102849310742").valid()).isTrue();
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "PESO20260415BPI0000192837465012").valid()).isTrue();
		var bankValid = ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPI-2026-441098");
		assertThat(bankValid.valid()).isTrue();
		assertThat(bankValid.displayReference()).isEqualTo("BPI-2026-441098");
		assertThat(bankValid.normalizedReference()).isEqualTo("BPI2026441098");

		// Too short (< 9 normalized chars) or too long (> 35)
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "12345678").code())
				.isEqualTo("INVALID_GCASH_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "A".repeat(35) + "1").code())
				.isEqualTo("INVALID_GCASH_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BP1234").code())
				.isEqualTo("INVALID_BANK_REFERENCE");

		// Invalid symbols or missing digits
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPIONLYTEXT").code())
				.isEqualTo("INVALID_BANK_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPI@2026!").code())
				.isEqualTo("INVALID_BANK_REFERENCE");

		// Fake GCash & Bank Transfer patterns
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "0000000000000").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "1234567890123").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "1212121212").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "123123123123").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "9876543210").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPI-000000").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "AB1AB1AB1").code())
				.isEqualTo("FAKE_REFERENCE_NUMBER");
	}

	@Test
	void resolveStatusReflectsPaidAndBalanceAmounts() {
		assertThat(BillService.resolveStatus(new BigDecimal("0.00"), new BigDecimal("5000.00")))
				.isEqualTo(BillStatus.UNPAID);
		assertThat(BillService.resolveStatus(new BigDecimal("2000.00"), new BigDecimal("3000.00")))
				.isEqualTo(BillStatus.PARTIAL);
		assertThat(BillService.resolveStatus(new BigDecimal("5000.00"), new BigDecimal("0.00")))
				.isEqualTo(BillStatus.PAID);
	}
}
