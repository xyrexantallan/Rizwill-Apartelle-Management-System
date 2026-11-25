package com.rizwill.rizwill_apartelle.Dto;

import java.time.Instant;
import com.rizwill.rizwill_apartelle.Entity.AppSetting;

public record AppSettingDto(
		String settingKey,
		String settingValue,
		String description,
		Instant updatedAt
) {

	public static AppSettingDto from(AppSetting setting) {
		return new AppSettingDto(
				setting.getSettingKey(),
				setting.getSettingValue(),
				setting.getDescription(),
				setting.getUpdatedAt()
		);
	}
}
