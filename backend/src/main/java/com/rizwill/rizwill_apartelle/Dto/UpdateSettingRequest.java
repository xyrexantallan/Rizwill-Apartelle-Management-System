package com.rizwill.rizwill_apartelle.Dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateSettingRequest(
		@NotBlank(message = "Setting value is required.")
		@Size(max = 500, message = "Setting value must not exceed 500 characters.")
		String settingValue,

		@Size(max = 500, message = "Description must not exceed 500 characters.")
		String description
) {
}
