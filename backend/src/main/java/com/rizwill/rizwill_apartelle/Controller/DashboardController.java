package com.rizwill.rizwill_apartelle.Controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Dto.DashboardDto;
import com.rizwill.rizwill_apartelle.Service.DashboardService;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

	private final DashboardService dashboardService;

	public DashboardController(DashboardService dashboardService) {
		this.dashboardService = dashboardService;
	}

	@GetMapping
	public DashboardDto getDashboard() {
		return dashboardService.getDashboard();
	}
}
