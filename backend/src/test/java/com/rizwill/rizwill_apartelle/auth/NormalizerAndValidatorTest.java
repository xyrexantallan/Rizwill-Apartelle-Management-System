package com.rizwill.rizwill_apartelle.auth;

import java.math.BigDecimal;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.CsvUtils;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.NameNormalizer;
import com.rizwill.rizwill_apartelle.Common.PhoneNormalizer;
import com.rizwill.rizwill_apartelle.Security.JwtService;
import com.rizwill.rizwill_apartelle.Service.PasswordValidator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NormalizerAndValidatorTest {

	@Test
	void phoneNormalizerStandardizesAndDetectsFakeNumbers() {
		assertThat(PhoneNormalizer.normalize("+63 917-452-8831")).isEqualTo("09174528831");
		assertThat(PhoneNormalizer.normalize("639174528831")).isEqualTo("09174528831");
		assertThat(PhoneNormalizer.normalize("(0917) 452.8831")).isEqualTo("09174528831");
		assertThat(PhoneNormalizer.isValidPhMobile("+639174528831")).isTrue();
		assertThat(PhoneNormalizer.isValidPhMobile("08174528831")).isFalse();

		assertThat(PhoneNormalizer.isObviouslyFake("09174528831")).isFalse();
		assertThat(PhoneNormalizer.isObviouslyFake("09111111111")).isTrue();
		assertThat(PhoneNormalizer.isObviouslyFake("09121212121")).isTrue();
		assertThat(PhoneNormalizer.isObviouslyFake("09123456789")).isTrue();
		assertThat(PhoneNormalizer.isObviouslyFake("09987654321")).isTrue();
		assertThat(PhoneNormalizer.isObviouslyFake("09170000000")).isTrue();

		assertThat(PhoneNormalizer.maskPhone("+639174528831")).isEqualTo("0917 ••• 8831");
		assertThat(PhoneNormalizer.hammingDistance("09174528831", "09174528832")).isEqualTo(1);
		assertThatThrownBy(() -> PhoneNormalizer.normalizeAndValidate("09123456789", "Contact number"))
				.isInstanceOf(BusinessRuleException.class);
	}

	@Test
	void nameNormalizerStripsAccentsSuffixesAndChecksSimilarity() {
		assertThat(NameNormalizer.normalize("Dela Cruz, José Niño Jr.")).isEqualTo("jose nino dela cruz");
		assertThat(NameNormalizer.normalize("  Maria   Santos III ")).isEqualTo("maria santos");
		assertThat(NameNormalizer.countParts("Juan Dela Cruz")).isEqualTo(3);

		assertThat(NameNormalizer.isSimilar("juan dela cruz", "juan santos dela cruz")).isTrue();
		assertThat(NameNormalizer.isSimilar("maria clara", "maria klara")).isTrue();
		assertThat(NameNormalizer.isSimilar("juan cruz", "pedro reyes")).isFalse();
	}

	@Test
	void moneyUtilsScalesAndFormatsPeso() {
		assertThat(MoneyUtils.scale(new BigDecimal("1234.567"))).isEqualByComparingTo("1234.57");
		assertThat(MoneyUtils.formatPeso(new BigDecimal("5000"))).isEqualTo("₱5,000.00");
		assertThat(MoneyUtils.formatPeso(new BigDecimal("-250.5"))).isEqualTo("-₱250.50");
	}

	@Test
	void passwordValidatorEnforcesAllRules() {
		assertThat(PasswordValidator.isValid("Strong@1")).isTrue();
		assertThat(PasswordValidator.isValid("Short@1")).isFalse();
		assertThat(PasswordValidator.isValid("lowercase@1")).isFalse();
		assertThat(PasswordValidator.isValid("UPPERCASE@1")).isFalse();
		assertThat(PasswordValidator.isValid("NoDigits@!")).isFalse();
		assertThat(PasswordValidator.isValid("NoSpecial123")).isFalse();

		assertThatThrownBy(() -> PasswordValidator.validate("weakpass"))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("at least 8 characters");
	}

	@Test
	void jwtServiceValidateSecretRejectsBlankShortAndPlaceholders() {
		assertThatThrownBy(() -> JwtService.validateSecret(null))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtService.validateSecret("   "))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtService.validateSecret("too-short-secret-123"))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtService.validateSecret("change-this-to-a-strong-random-jwt-secret-key-at-least-32-chars"))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> JwtService.validateSecret("rizwill-apartelle-dev-jwt-secret-key-change-me-in-production-2026!"))
				.isInstanceOf(IllegalStateException.class);

		JwtService.validateSecret("prod-signing-key-9f8e7d6c5b4a3210-with-sufficient-entropy");
	}

	@Test
	void csvUtilsEscapeCellNeutralizesLeadingWhitespaceNewlinesAndPipes() {
		assertThat(CsvUtils.escapeCell("=1+1")).isEqualTo("'=1+1");
		assertThat(CsvUtils.escapeCell("   =CMD|' /C calc'!A0")).isEqualTo("'   =CMD|' /C calc'!A0");
		assertThat(CsvUtils.escapeCell("  +SUM(A1:A2)")).isEqualTo("'  +SUM(A1:A2)");
		assertThat(CsvUtils.escapeCell("|calc")).isEqualTo("'|calc");
		assertThat(CsvUtils.escapeCell("  |calc")).isEqualTo("'  |calc");
		assertThat(CsvUtils.escapeCell("\n=1+1")).isEqualTo("\"'\n=1+1\"");
		assertThat(CsvUtils.escapeCell("Room 101")).isEqualTo("Room 101");
		assertThat(CsvUtils.escapeCell("Line1\nLine2")).isEqualTo("\"Line1\nLine2\"");
	}
}
