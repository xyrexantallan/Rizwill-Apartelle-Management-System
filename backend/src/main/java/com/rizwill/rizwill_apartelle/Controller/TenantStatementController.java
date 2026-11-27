package com.rizwill.rizwill_apartelle.Controller;

import com.rizwill.rizwill_apartelle.Dto.TenantStatementDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.rizwill.rizwill_apartelle.Service.BillingSummaryService;

@RestController
@RequestMapping("/api/tenants")
public class TenantStatementController {

	private final BillingSummaryService billingSummaryService;

	public TenantStatementController(BillingSummaryService billingSummaryService) {
		this.billingSummaryService = billingSummaryService;
	}

	@GetMapping("/{tenantId}/statement")
	public TenantStatementDto getTenantStatement(@PathVariable Long tenantId) {
		return billingSummaryService.getTenantStatement(tenantId);
	}
}
