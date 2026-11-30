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
import com.rizwill.rizwill_apartelle.Entity.BillStatus;
import com.rizwill.rizwill_apartelle.Entity.Payment;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select p from Payment p where p.id = :id")
	Optional<Payment> findByIdForUpdate(@Param("id") Long id);

	@Query("select p.bill.id from Payment p where p.id = :id")
	Optional<Long> findBillIdById(@Param("id") Long id);

	@Override
	@EntityGraph(attributePaths = {"bill", "bill.room", "tenant", "recordedBy"})
	Page<Payment> findAll(Specification<Payment> spec, Pageable pageable);

	@Override
	@EntityGraph(attributePaths = {"bill", "bill.room", "tenant", "recordedBy"})
	List<Payment> findAll(Specification<Payment> spec, Sort sort);

	boolean existsByNormalizedReferenceNumber(String normalizedReferenceNumber);

	boolean existsByNormalizedReferenceNumberAndIdNot(String normalizedReferenceNumber, Long id);

	@Query("""
			select p from Payment p
			join fetch p.tenant t
			join fetch p.bill b
			where p.normalizedReferenceNumber = :normalized
			""")
	Optional<Payment> findFirstByNormalizedReferenceWithDetails(@Param("normalized") String normalized);

	@Query("""
			select p from Payment p
			join fetch p.tenant t
			join fetch p.bill b
			where p.normalizedReferenceNumber = :normalized
			  and p.id <> :excludeId
			""")
	Optional<Payment> findFirstByNormalizedReferenceAndIdNotWithDetails(
			@Param("normalized") String normalized,
			@Param("excludeId") Long excludeId
	);

	long countByBillId(Long billId);

	@Query("select p.bill.id, count(p) from Payment p where p.bill.id in :billIds group by p.bill.id")
	List<Object[]> countByBillIdIn(@Param("billIds") Collection<Long> billIds);

	@Query("""
			select p from Payment p
			join fetch p.bill b
			join fetch b.room r
			join fetch p.tenant t
			join fetch p.recordedBy u
			where p.bill.id = :billId
			order by p.paymentDate desc, p.createdAt desc, p.id desc
			""")
	List<Payment> findByBillIdWithDetails(@Param("billId") Long billId);

	@Query("""
			select p from Payment p
			join fetch p.bill b
			join fetch b.room r
			join fetch p.tenant t
			join fetch p.recordedBy u
			where p.id = :id
			""")
	Optional<Payment> findByIdWithDetails(@Param("id") Long id);

	@Query("""
			select p from Payment p
			join fetch p.bill b
			join fetch b.room r
			join fetch p.tenant t
			join fetch p.recordedBy u
			where p.tenant.id = :tenantId
			order by p.paymentDate desc, p.createdAt desc, p.id desc
			""")
	List<Payment> findByTenantIdWithDetails(@Param("tenantId") Long tenantId);

	@Query("select coalesce(sum(p.amount), 0) from Payment p where p.bill.id = :billId")
	BigDecimal sumAmountByBillId(@Param("billId") Long billId);

	@Query("select coalesce(sum(p.amount), 0) from Payment p where p.bill.id = :billId and p.id <> :excludePaymentId")
	BigDecimal sumAmountByBillIdAndIdNot(@Param("billId") Long billId, @Param("excludePaymentId") Long excludePaymentId);

	@Query("""
			select coalesce(sum(p.amount), 0) from Payment p
			where p.paymentDate >= :startDate
			and p.paymentDate <= :endDate
			and p.bill.status <> :excludedStatus
			""")
	BigDecimal sumAmountByPaymentDateBetweenAndBillStatusNot(
			@Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate,
			@Param("excludedStatus") BillStatus excludedStatus
	);

	Optional<Payment> findTopByReceiptNumberStartingWithOrderByReceiptNumberDesc(String prefix);

	@Query("select p.receiptNumber from Payment p where p.receiptNumber like concat(:prefix, '%')")
	List<String> findReceiptNumbersByPrefix(@Param("prefix") String prefix);

	@Query("""
			select p from Payment p
			join fetch p.bill b
			join fetch b.room r
			join fetch p.tenant t
			join fetch p.recordedBy u
			where (:dateFrom is null or p.paymentDate >= :dateFrom)
			  and (:dateTo is null or p.paymentDate <= :dateTo)
			  and (:recordedById is null or u.id = :recordedById)
			order by p.paymentDate desc, p.createdAt desc, p.id desc
			""")
	List<Payment> findForCollectionSummary(
			@Param("dateFrom") LocalDate dateFrom,
			@Param("dateTo") LocalDate dateTo,
			@Param("recordedById") Long recordedById
	);
}
