package com.rizwill.rizwill_apartelle.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.rizwill.rizwill_apartelle.Dto.BillDto;
import com.rizwill.rizwill_apartelle.Dto.MonthlyIncomeSummary;
import com.rizwill.rizwill_apartelle.Dto.PaymentDto;
import com.rizwill.rizwill_apartelle.Dto.TenantStatementDto;
import com.rizwill.rizwill_apartelle.Dto.TenantUnpaidSummary;
import com.rizwill.rizwill_apartelle.Common.MoneyUtils;
import com.rizwill.rizwill_apartelle.Common.ResourceNotFoundException;
import com.rizwill.rizwill_apartelle.Entity.Room;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Repository.TenantRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Repository.BillRepository;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Repository.PaymentRepository;

@Service
public class BillingSummaryService implements TenantUnpaidBalanceLookup {

	private final BillRepository billRepository;
	private final PaymentRepository paymentRepository;
	private final TenantRepository tenantRepository;
	private final BillService billService;
	private final Clock clock;

	public BillingSummaryService(
			BillRepository billRepository,
			PaymentRepository paymentRepository,
			TenantRepository tenantRepository,
			BillService billService,
			Clock clock
	) {
		this.billRepository = billRepository;
		this.paymentRepository = paymentRepository;
		this.tenantRepository = tenantRepository;
		this.billService = billService;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public UnpaidBalanceSummary getUnpaidSummary(Long tenantId) {
		TenantUnpaidSummary summary = getUnpaidSummaryForTenant(tenantId);
		return new UnpaidBalanceSummary(summary.unpaidBillCount(), summary.unpaidBalance());
	}

	@Transactional(readOnly = true)
	public TenantUnpaidSummary getUnpaidSummaryForTenant(Long tenantId) {
		long unpaidCount = billRepository.countByTenantIdAndStatusIn(tenantId, BillService.UNPAID_STATUSES);
		BigDecimal unpaidBalance = MoneyUtils.scale(
				billRepository.sumBalanceByTenantIdAndStatusIn(tenantId, BillService.UNPAID_STATUSES)
		);
		return new TenantUnpaidSummary(unpaidCount, unpaidBalance);
	}

	@Transactional(readOnly = true)
	public MonthlyIncomeSummary getMonthlyIncomeSummary(YearMonth month) {
		YearMonth target = month != null ? month : YearMonth.now(clock);
		String billingMonth = target.toString();

		BigDecimal expectedIncome = MoneyUtils.scale(
				billRepository.sumTotalAmountByBillingMonthAndStatusNot(billingMonth, BillStatus.VOIDED)
		);
		BigDecimal collectedIncome = MoneyUtils.scale(
				paymentRepository.sumAmountByPaymentDateBetweenAndBillStatusNot(
						target.atDay(1),
						target.atEndOfMonth(),
						BillStatus.VOIDED
				)
		);

		return new MonthlyIncomeSummary(billingMonth, expectedIncome, collectedIncome);
	}

	@Transactional(readOnly = true)
	public TenantStatementDto getTenantStatement(Long tenantId) {
		Tenant tenant = tenantRepository.findById(tenantId)
				.orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId));

		Room room = tenant.getRoom();
		LocalDate todayPh = LocalDate.now(clock);

		List<Bill> bills = billRepository.findByTenantIdWithDetails(tenantId);
		Map<Long, Long> paymentCounts = billService.loadPaymentCounts(bills);

		List<BillDto> allBillDtos = new ArrayList<>(bills.size());
		List<BillDto> activeBills = new ArrayList<>();
		List<BillDto> voidedBills = new ArrayList<>();

		BigDecimal totalBilled = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal totalPaid = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal totalPaidOnVoidedBills = MoneyUtils.scale(BigDecimal.ZERO);
		BigDecimal outstandingBalance = MoneyUtils.scale(BigDecimal.ZERO);
		long unpaidBillCount = 0L;

		for (Bill bill : bills) {
			BillDto dto = BillDto.from(bill, paymentCounts.getOrDefault(bill.getId(), 0L), todayPh);
			allBillDtos.add(dto);
			if (bill.getStatus() == BillStatus.VOIDED) {
				voidedBills.add(dto);
				totalPaidOnVoidedBills = MoneyUtils.scale(totalPaidOnVoidedBills.add(bill.getPaidAmount()));
			} else {
				activeBills.add(dto);
				totalBilled = MoneyUtils.scale(totalBilled.add(bill.getTotalAmount()));
				totalPaid = MoneyUtils.scale(totalPaid.add(bill.getPaidAmount()));
				if (bill.getStatus() == BillStatus.UNPAID || bill.getStatus() == BillStatus.PARTIAL) {
					outstandingBalance = MoneyUtils.scale(outstandingBalance.add(bill.getBalanceAmount()));
					unpaidBillCount++;
				}
			}
		}

		List<PaymentDto> payments = paymentRepository.findByTenantIdWithDetails(tenantId)
				.stream()
				.map(PaymentDto::from)
				.toList();

		return new TenantStatementDto(
				tenant.getId(),
				tenant.getFullName(),
				tenant.getContactNumber(),
				tenant.getStatus(),
				tenant.getMoveInDate(),
				tenant.getMoveOutDate(),
				room != null ? room.getId() : null,
				room != null ? room.getRoomNumber() : null,
				room != null ? room.getStatus() : null,
				room != null ? MoneyUtils.scale(room.getMonthlyRate()) : null,
				activeBills,
				voidedBills,
				allBillDtos,
				payments,
				totalBilled,
				totalPaid,
				totalPaidOnVoidedBills,
				outstandingBalance,
				unpaidBillCount,
				OffsetDateTime.now(clock)
		);
	}
}
