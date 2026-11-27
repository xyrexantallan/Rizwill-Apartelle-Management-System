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

		// Valid GCash (9 to 13 digits with optional spaces/hyphens)
		var gcash13 = ReferenceNumberValidator.validate(PaymentMethod.GCASH, " 1028  4931-0742-5 ");
		assertThat(gcash13.valid()).isTrue();
		assertThat(gcash13.displayReference()).isEqualTo("1028 4931-0742-5");
		assertThat(gcash13.normalizedReference()).isEqualTo("1028493107425");

		var gcash9 = ReferenceNumberValidator.validate(PaymentMethod.GCASH, "884210935");
		assertThat(gcash9.valid()).isTrue();
		assertThat(gcash9.normalizedReference()).isEqualTo("884210935");

		// Invalid GCash (letters, too short, too long)
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "GCASH-88421093").code())
				.isEqualTo("INVALID_GCASH_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "12345678").code())
				.isEqualTo("INVALID_GCASH_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.GCASH, "10284931074259").code())
				.isEqualTo("INVALID_GCASH_REFERENCE");

		// Fake GCash patterns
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

		// Valid Bank Transfer (6 to 30 alphanumeric + at least 1 digit)
		var bankValid = ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPI-2026-441098");
		assertThat(bankValid.valid()).isTrue();
		assertThat(bankValid.normalizedReference()).isEqualTo("BPI2026441098");

		// Invalid Bank Transfer (missing digit, special symbols, too short)
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPIONLY").code())
				.isEqualTo("INVALID_BANK_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BPI@2026!").code())
				.isEqualTo("INVALID_BANK_REFERENCE");
		assertThat(ReferenceNumberValidator.validate(PaymentMethod.BANK_TRANSFER, "BP12").code())
				.isEqualTo("INVALID_BANK_REFERENCE");

		// Fake Bank Transfer patterns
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
