package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.rizwill.rizwill_apartelle.Common.AuditMapBuilder;
import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Dto.AppSettingDto;
import com.rizwill.rizwill_apartelle.Dto.UpdateSettingRequest;
import com.rizwill.rizwill_apartelle.Entity.AppSetting;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Repository.AppSettingRepository;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Order(2)
public class AppSettingService implements ApplicationRunner {

	public static final String KEY_REPAIR_AUTO_APPROVE_LIMIT = "repair_auto_approve_limit";
	public static final BigDecimal MAX_REPAIR_AUTO_APPROVE_LIMIT = new BigDecimal("1000000.00");

	public static final String KEY_DEFAULT_ELECTRICITY_RATE = "default_electricity_rate";
	public static final BigDecimal DEFAULT_ELECTRICITY_RATE = new BigDecimal("12.50");

	public static final String KEY_DEFAULT_WATER_RATE = "default_water_rate";
	public static final BigDecimal DEFAULT_WATER_RATE = new BigDecimal("50.00");

	public static final BigDecimal MAX_UTILITY_RATE = new BigDecimal("500.00");

	public static final String KEY_DEFAULT_BILL_DUE_DAY = "default_bill_due_day";
	public static final int DEFAULT_BILL_DUE_DAY = 5;
	public static final int MIN_BILL_DUE_DAY = 1;
	public static final int MAX_BILL_DUE_DAY = 28;

	public static final String KEY_REPAIR_CARETAKER_OVERRUN_PERCENT = "repair_caretaker_overrun_percent";
	public static final BigDecimal DEFAULT_REPAIR_CARETAKER_OVERRUN_PERCENT = new BigDecimal("20.00");
	public static final BigDecimal MAX_CARETAKER_OVERRUN_PERCENT = new BigDecimal("200.00");

	public static final Set<String> ALLOWED_KEYS = Set.of(
			KEY_REPAIR_AUTO_APPROVE_LIMIT,
			KEY_DEFAULT_ELECTRICITY_RATE,
			KEY_DEFAULT_WATER_RATE,
			KEY_DEFAULT_BILL_DUE_DAY,
			KEY_REPAIR_CARETAKER_OVERRUN_PERCENT
	);

	private final AppSettingRepository settingRepository;
	private final AppProperties appProperties;
	private final AuditService auditService;
	private final Clock clock;

	public AppSettingService(
			AppSettingRepository settingRepository,
			AppProperties appProperties,
			AuditService auditService,
			Clock clock
	) {
		this.settingRepository = settingRepository;
		this.appProperties = appProperties;
		this.auditService = auditService;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		BigDecimal defaultLimit = MoneyUtils.scale(appProperties.getRepair().getAutoApproveLimit());
		seedIfMissing(
				KEY_REPAIR_AUTO_APPROVE_LIMIT,
				defaultLimit.toPlainString(),
				"Maximum repair cost (PHP) that Caretakers can auto-approve without Landlord approval."
		);
		seedIfMissing(
				KEY_DEFAULT_ELECTRICITY_RATE,
				DEFAULT_ELECTRICITY_RATE.toPlainString(),
				"Default electricity rate per kWh (PHP) used when billing by meter reading."
		);
		seedIfMissing(
				KEY_DEFAULT_WATER_RATE,
				DEFAULT_WATER_RATE.toPlainString(),
				"Default water rate per cubic meter (PHP) used when billing by meter reading."
		);
		seedIfMissing(
				KEY_DEFAULT_BILL_DUE_DAY,
				String.valueOf(DEFAULT_BILL_DUE_DAY),
				"Default day of the billing month (1–28) used when generating monthly bills."
		);
		seedIfMissing(
				KEY_REPAIR_CARETAKER_OVERRUN_PERCENT,
				DEFAULT_REPAIR_CARETAKER_OVERRUN_PERCENT.toPlainString(),
				"Maximum percentage above estimated repair cost that Caretakers can complete."
		);
	}

	private void seedIfMissing(String key, String defaultValue, String description) {
		if (!settingRepository.existsById(key)) {
			settingRepository.save(new AppSetting(key, defaultValue, description, clock.instant()));
		}
	}

	@Transactional(readOnly = true)
	public BigDecimal getRepairAutoApproveLimit() {
		return settingRepository.findById(KEY_REPAIR_AUTO_APPROVE_LIMIT)
				.map(s -> MoneyUtils.scale(new BigDecimal(s.getSettingValue().trim())))
				.orElseGet(() -> MoneyUtils.scale(appProperties.getRepair().getAutoApproveLimit()));
	}

	@Transactional(readOnly = true)
	public BigDecimal getDefaultElectricityRate() {
		return getRateSetting(KEY_DEFAULT_ELECTRICITY_RATE, DEFAULT_ELECTRICITY_RATE);
	}

	@Transactional(readOnly = true)
	public BigDecimal getDefaultWaterRate() {
		return getRateSetting(KEY_DEFAULT_WATER_RATE, DEFAULT_WATER_RATE);
	}

	@Transactional(readOnly = true)
	public int getDefaultBillDueDay() {
		return settingRepository.findById(KEY_DEFAULT_BILL_DUE_DAY)
				.map(s -> {
					try {
						int day = Integer.parseInt(s.getSettingValue().trim());
						return (day >= MIN_BILL_DUE_DAY && day <= MAX_BILL_DUE_DAY) ? day : DEFAULT_BILL_DUE_DAY;
					} catch (NumberFormatException ex) {
						return DEFAULT_BILL_DUE_DAY;
					}
				})
				.orElse(DEFAULT_BILL_DUE_DAY);
	}

	@Transactional(readOnly = true)
	public BigDecimal getRepairCaretakerOverrunPercent() {
		return settingRepository.findById(KEY_REPAIR_CARETAKER_OVERRUN_PERCENT)
				.map(s -> {
					try {
						return MoneyUtils.scale(new BigDecimal(s.getSettingValue().trim()));
					} catch (NumberFormatException ex) {
						return DEFAULT_REPAIR_CARETAKER_OVERRUN_PERCENT;
					}
				})
				.orElse(DEFAULT_REPAIR_CARETAKER_OVERRUN_PERCENT);
	}

	private BigDecimal getRateSetting(String key, BigDecimal fallback) {
		return settingRepository.findById(key)
				.map(s -> {
					try {
						return formatRateValue(new BigDecimal(s.getSettingValue().trim()));
					} catch (NumberFormatException ex) {
						return fallback;
					}
				})
				.orElse(fallback);
	}

	private BigDecimal formatRateValue(BigDecimal parsed) {
		BigDecimal stripped = parsed.stripTrailingZeros();
		return stripped.scale() < 2
				? parsed.setScale(2, RoundingMode.HALF_UP)
				: stripped;
	}

	private BigDecimal parseDecimalSetting(
			String rawValue,
			String invalidNumberMessage,
			BigDecimal minInclusive,
			boolean allowZero,
			BigDecimal maxInclusive,
			String minMessage,
			String maxMessage
	) {
		try {
			BigDecimal parsed = new BigDecimal(rawValue);
			if (allowZero ? parsed.compareTo(minInclusive) < 0 : parsed.compareTo(minInclusive) <= 0) {
				throw BusinessRuleException.unprocessable("INVALID_SETTING_VALUE", minMessage);
			}
			if (parsed.compareTo(maxInclusive) > 0) {
				throw BusinessRuleException.unprocessable("INVALID_SETTING_VALUE", maxMessage);
			}
			return parsed;
		} catch (NumberFormatException ex) {
			throw BusinessRuleException.unprocessable("INVALID_SETTING_VALUE", invalidNumberMessage);
		}
	}

	@Transactional(readOnly = true)
	public List<AppSettingDto> findAll() {
		return settingRepository.findAll(Sort.by(Sort.Direction.ASC, "settingKey"))
				.stream()
				.map(AppSettingDto::from)
				.toList();
	}

	@Transactional(readOnly = true)
	public AppSettingDto findByKey(String key) {
		String trimmedKey = key != null ? key.trim() : "";
		if (!ALLOWED_KEYS.contains(trimmedKey)) {
			throw new ResourceNotFoundException("Setting", trimmedKey);
		}
		return AppSettingDto.from(ResourceNotFoundException.requireFound(settingRepository.findById(trimmedKey), "Setting", trimmedKey));
	}

	@Transactional
	public AppSettingDto update(String key, UpdateSettingRequest request) {
		String trimmedKey = key != null ? key.trim() : "";
		if (!ALLOWED_KEYS.contains(trimmedKey)) {
			throw new ResourceNotFoundException("Setting", trimmedKey);
		}
		String value = request.settingValue().trim();

		if (KEY_REPAIR_AUTO_APPROVE_LIMIT.equals(trimmedKey)) {
			BigDecimal parsed = parseDecimalSetting(
					value,
					"Repair auto-approve limit must be a valid decimal number.",
					BigDecimal.ZERO,
					true,
					MAX_REPAIR_AUTO_APPROVE_LIMIT,
					"Repair auto-approve limit cannot be negative.",
					"Repair auto-approve limit cannot exceed ₱1,000,000.00."
			);
			value = MoneyUtils.scale(parsed).toPlainString();
		} else if (KEY_DEFAULT_ELECTRICITY_RATE.equals(trimmedKey) || KEY_DEFAULT_WATER_RATE.equals(trimmedKey)) {
			String label = KEY_DEFAULT_ELECTRICITY_RATE.equals(trimmedKey)
					? "Default electricity rate"
					: "Default water rate";
			BigDecimal parsed = parseDecimalSetting(
					value,
					label + " must be a valid decimal number.",
					BigDecimal.ZERO,
					false,
					MAX_UTILITY_RATE,
					label + " must be greater than ₱0.00.",
					label + " cannot exceed ₱500.00."
			);
			if (parsed.stripTrailingZeros().scale() > 4) {
				throw BusinessRuleException.unprocessable(
						"INVALID_SETTING_VALUE",
						label + " cannot have more than 4 decimal places."
				);
			}
			value = formatRateValue(parsed).toPlainString();
		} else if (KEY_DEFAULT_BILL_DUE_DAY.equals(trimmedKey)) {
			try {
				int day = Integer.parseInt(value);
				if (day < MIN_BILL_DUE_DAY || day > MAX_BILL_DUE_DAY) {
					throw BusinessRuleException.unprocessable(
							"INVALID_SETTING_VALUE",
							"Default bill due day must be between 1 and 28."
					);
				}
				value = String.valueOf(day);
			} catch (NumberFormatException ex) {
				throw BusinessRuleException.unprocessable(
						"INVALID_SETTING_VALUE",
						"Default bill due day must be a whole number between 1 and 28."
				);
			}
		} else if (KEY_REPAIR_CARETAKER_OVERRUN_PERCENT.equals(trimmedKey)) {
			BigDecimal parsed = parseDecimalSetting(
					value,
					"Caretaker overrun tolerance must be a valid decimal number.",
					BigDecimal.ZERO,
					true,
					MAX_CARETAKER_OVERRUN_PERCENT,
					"Caretaker overrun tolerance cannot be negative.",
					"Caretaker overrun tolerance cannot exceed 200%."
			);
			value = MoneyUtils.scale(parsed).toPlainString();
		}

		final String finalValue = value;
		AppSetting setting = settingRepository.findById(trimmedKey)
				.orElseGet(() -> new AppSetting(trimmedKey, finalValue, request.description(), clock.instant()));
		String beforeValue = setting.getSettingValue();
		String beforeDescription = setting.getDescription();
		setting.setSettingValue(finalValue);
		if (request.description() != null) {
			setting.setDescription(request.description().trim());
		}
		setting.setUpdatedAt(clock.instant());
		AppSetting saved = settingRepository.save(setting);

		Map<String, Object> oldValues = AuditMapBuilder.of()
				.put("settingKey", trimmedKey)
				.put("settingValue", beforeValue)
				.put("description", beforeDescription)
				.build();
		Map<String, Object> newValues = AuditMapBuilder.of()
				.put("settingKey", trimmedKey)
				.put("settingValue", saved.getSettingValue())
				.put("description", saved.getDescription())
				.build();
		auditService.record(
				AuditAction.SETTING_UPDATE,
				AuditEntityType.SETTING,
				null,
				"Updated setting " + trimmedKey + " to " + saved.getSettingValue(),
				oldValues,
				newValues
		);
		return AppSettingDto.from(saved);
	}
}
