package com.rizwill.rizwill_apartelle.Controller;

import java.util.List;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Dto.AppSettingDto;
import com.rizwill.rizwill_apartelle.Service.AppSettingService;
import com.rizwill.rizwill_apartelle.Dto.UpdateSettingRequest;

@RestController
@RequestMapping("/api/settings")
public class AppSettingController {

	private final AppSettingService settingService;

	public AppSettingController(AppSettingService settingService) {
		this.settingService = settingService;
	}

	@GetMapping
	public List<AppSettingDto> getAllSettings() {
		return settingService.findAll();
	}

	@GetMapping("/{key}")
	public AppSettingDto getSetting(@PathVariable String key) {
		return settingService.findByKey(key);
	}

	@PutMapping("/{key}")
	@PreAuthorize("hasRole('LANDLORD')")
	public AppSettingDto updateSetting(
			@PathVariable String key,
			@Valid @RequestBody UpdateSettingRequest request
	) {
		return settingService.update(key, request);
	}
}
