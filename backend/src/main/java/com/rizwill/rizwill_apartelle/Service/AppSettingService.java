package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.BusinessRuleException;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Security.AppProperties;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.AppSetting;
import com.rizwill.rizwill_apartelle.Dto.AppSettingDto;
import com.rizwill.rizwill_apartelle.Repository.AppSettingRepository;
import com.rizwill.rizwill_apartelle.Dto.UpdateSettingRequest;

@Service
@Order(2)
public class AppSettingService implements ApplicationRunner {

	public static final String KEY_REPAIR_AUTO_APPROVE_LIMIT = "repair_auto_approve_limit";
	public static final BigDecimal MAX_REPAIR_AUTO_APPROVE_LIMIT = new BigDecimal("1000000.00");

	private final AppSettingRepository settingRepository;
	private final AppProperties appProperties;
	private final Clock clock;

	public AppSettingService(
			AppSettingRepository settingRepository,
			AppProperties appProperties,
			Clock clock
	) {
		this.settingRepository = settingRepository;
		this.appProperties = appProperties;
		this.clock = clock;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		if (!settingRepository.existsById(KEY_REPAIR_AUTO_APPROVE_LIMIT)) {
			BigDecimal defaultLimit = MoneyUtils.scale(appProperties.getRepair().getAutoApproveLimit());
			AppSetting setting = new AppSetting(
					KEY_REPAIR_AUTO_APPROVE_LIMIT,
					defaultLimit.toPlainString(),
					"Maximum repair cost (PHP) that Caretakers can auto-approve without Landlord approval.",
					clock.instant()
			);
			settingRepository.save(setting);
		}
	}

	@Transactional(readOnly = true)
	public BigDecimal getRepairAutoApproveLimit() {
		return settingRepository.findById(KEY_REPAIR_AUTO_APPROVE_LIMIT)
				.map(s -> MoneyUtils.scale(new BigDecimal(s.getSettingValue().trim())))
				.orElseGet(() -> MoneyUtils.scale(appProperties.getRepair().getAutoApproveLimit()));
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
		AppSetting setting = settingRepository.findById(key)
				.orElseThrow(() -> new ResourceNotFoundException("Setting", key));
		return AppSettingDto.from(setting);
	}

	@Transactional
	public AppSettingDto update(String key, UpdateSettingRequest request) {
		String trimmedKey = key.trim();
		String value = request.settingValue().trim();

		if (KEY_REPAIR_AUTO_APPROVE_LIMIT.equals(trimmedKey)) {
			try {
				BigDecimal parsed = new BigDecimal(value);
				if (parsed.compareTo(BigDecimal.ZERO) < 0) {
					throw BusinessRuleException.unprocessable(
							"INVALID_SETTING_VALUE",
							"Repair auto-approve limit cannot be negative."
					);
				}
				if (parsed.compareTo(MAX_REPAIR_AUTO_APPROVE_LIMIT) > 0) {
					throw BusinessRuleException.unprocessable(
							"INVALID_SETTING_VALUE",
							"Repair auto-approve limit cannot exceed ₱1,000,000.00."
					);
				}
				value = MoneyUtils.scale(parsed).toPlainString();
			} catch (NumberFormatException ex) {
				throw BusinessRuleException.unprocessable(
						"INVALID_SETTING_VALUE",
						"Repair auto-approve limit must be a valid decimal number."
				);
			}
		}

		final String finalValue = value;
		AppSetting setting = settingRepository.findById(trimmedKey)
				.orElseGet(() -> new AppSetting(trimmedKey, finalValue, request.description(), clock.instant()));
		setting.setSettingValue(finalValue);
		if (request.description() != null) {
			setting.setDescription(request.description().trim());
		}
		setting.setUpdatedAt(clock.instant());
		return AppSettingDto.from(settingRepository.save(setting));
	}
}
