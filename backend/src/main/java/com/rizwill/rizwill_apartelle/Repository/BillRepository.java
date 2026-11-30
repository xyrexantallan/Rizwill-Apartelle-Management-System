package com.rizwill.rizwill_apartelle.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.rizwill.rizwill_apartelle.Entity.Bill;
import com.rizwill.rizwill_apartelle.Entity.BillStatus;

public interface BillRepository extends JpaRepository<Bill, Long>, JpaSpecificationExecutor<Bill> {

	@Override
	@EntityGraph(attributePaths = {"tenant", "room", "createdBy", "voidedBy"})
	Page<Bill> findAll(Specification<Bill> spec, Pageable pageable);

	@Override
	@EntityGraph(attributePaths = {"tenant", "room", "createdBy", "voidedBy"})
	List<Bill> findAll(Specification<Bill> spec, Sort sort);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select b from Bill b where b.id = :id")
	Optional<Bill> findByIdForUpdate(@Param("id") Long id);

	@Query("""
			select b from Bill b
			join fetch b.tenant t
			join fetch b.room r
			join fetch b.createdBy cb
			left join fetch b.voidedBy vb
			where b.id = :id
			""")
	Optional<Bill> findByIdWithDetails(@Param("id") Long id);

	boolean existsByTenantIdAndBillingMonthAndStatusNot(Long tenantId, String billingMonth, BillStatus status);

	@Query("""
			select b from Bill b
			join fetch b.tenant t
			join fetch b.room r
			join fetch b.createdBy cb
			left join fetch b.voidedBy vb
			where b.status in :statuses and b.dueDate < :today
			order by b.dueDate asc, b.id asc
			""")
	List<Bill> findOverdueBills(@Param("statuses") Collection<BillStatus> statuses, @Param("today") LocalDate today);

	@Query("""
			select b from Bill b
			join fetch b.tenant t
			join fetch b.room r
			join fetch b.createdBy cb
			left join fetch b.voidedBy vb
			where b.tenant.id = :tenantId
			order by b.billingMonth desc, b.createdAt desc, b.id desc
			""")
	List<Bill> findByTenantIdWithDetails(@Param("tenantId") Long tenantId);

	long countByTenantIdAndStatusIn(Long tenantId, Collection<BillStatus> statuses);

	@Query("select coalesce(sum(b.balanceAmount), 0) from Bill b where b.tenant.id = :tenantId and b.status in :statuses")
	BigDecimal sumBalanceByTenantIdAndStatusIn(
			@Param("tenantId") Long tenantId,
			@Param("statuses") Collection<BillStatus> statuses
	);

	@Query("select coalesce(sum(b.totalAmount), 0) from Bill b where b.billingMonth = :billingMonth and b.status <> :excludedStatus")
	BigDecimal sumTotalAmountByBillingMonthAndStatusNot(
			@Param("billingMonth") String billingMonth,
			@Param("excludedStatus") BillStatus excludedStatus
	);

	@Query("select coalesce(sum(b.paidAmount), 0) from Bill b where b.billingMonth = :billingMonth and b.status <> :excludedStatus")
	BigDecimal sumPaidAmountByBillingMonthAndStatusNot(
			@Param("billingMonth") String billingMonth,
			@Param("excludedStatus") BillStatus excludedStatus
	);

	@Query("""
			select b from Bill b
			join fetch b.tenant t
			join fetch b.room r
			join fetch b.createdBy cb
			left join fetch b.voidedBy vb
			where b.status in :statuses
			order by b.dueDate asc, b.id asc
			""")
	List<Bill> findByStatusInWithDetails(@Param("statuses") Collection<BillStatus> statuses);

	@Query("select distinct b.tenant.id from Bill b where b.billingMonth = :billingMonth and b.status <> :excludedStatus")
	List<Long> findBilledTenantIdsForMonth(
			@Param("billingMonth") String billingMonth,
			@Param("excludedStatus") BillStatus excludedStatus
	);

	@Query("""
			select b from Bill b
			join fetch b.room r
			where b.tenant.id in :tenantIds
			  and b.status <> :excludedStatus
			  and b.billingMonth < :billingMonth
			order by b.tenant.id asc, b.billingMonth desc, b.createdAt desc, b.id desc
			""")
	List<Bill> findLatestNonVoidedForTenants(
			@Param("tenantIds") Collection<Long> tenantIds,
			@Param("excludedStatus") BillStatus excludedStatus,
			@Param("billingMonth") String billingMonth
	);
}
