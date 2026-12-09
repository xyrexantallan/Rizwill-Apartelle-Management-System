package com.rizwill.rizwill_apartelle.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Entity.RepairRequest;
import com.rizwill.rizwill_apartelle.Enum.RepairCategory;
import com.rizwill.rizwill_apartelle.Enum.RepairPriority;
import com.rizwill.rizwill_apartelle.Enum.RepairStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepairRequestRepository
		extends JpaRepository<RepairRequest, Long>, JpaSpecificationExecutor<RepairRequest> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from RepairRequest r where r.id = :id")
	Optional<RepairRequest> findByIdForUpdate(@Param("id") Long id);

	@Override
	@EntityGraph(attributePaths = {"room", "reportedBy"})
	Page<RepairRequest> findAll(Specification<RepairRequest> spec, Pageable pageable);

	@Override
	@EntityGraph(attributePaths = {"room", "reportedBy"})
	Optional<RepairRequest> findById(Long id);

	boolean existsByRoomIdAndCategoryAndStatusIn(
			Long roomId,
			RepairCategory category,
			Collection<RepairStatus> statuses
	);

	boolean existsByRoomIdAndCategoryAndStatusInAndIdNot(
			Long roomId,
			RepairCategory category,
			Collection<RepairStatus> statuses,
			Long id
	);

	long countByStatus(RepairStatus status);

	long countByStatusIn(Collection<RepairStatus> statuses);

	long countByStatusAndPriority(RepairStatus status, RepairPriority priority);

	@Query("""
			SELECT r FROM RepairRequest r
			JOIN FETCH r.room
			LEFT JOIN FETCH r.reportedBy
			WHERE r.status = :status
			ORDER BY
				CASE
					WHEN r.priority = :urgent THEN 1
					WHEN r.priority = :high THEN 2
					WHEN r.priority = :medium THEN 3
					WHEN r.priority = :low THEN 4
					ELSE 5
				END ASC,
				r.reportedDate ASC,
				r.id ASC
			""")
	List<RepairRequest> findByStatusOrderedByPriority(
			@Param("status") RepairStatus status,
			@Param("urgent") RepairPriority urgent,
			@Param("high") RepairPriority high,
			@Param("medium") RepairPriority medium,
			@Param("low") RepairPriority low
	);

	default List<RepairRequest> findPendingApprovalsOrdered() {
		return findByStatusOrderedByPriority(
				RepairStatus.PENDING_APPROVAL,
				RepairPriority.URGENT,
				RepairPriority.HIGH,
				RepairPriority.MEDIUM,
				RepairPriority.LOW
		);
	}

	@Query("""
			SELECT SUM(r.actualCost)
			FROM RepairRequest r
			WHERE r.status = :status
				AND r.resolvedDate >= :startDate
				AND r.resolvedDate <= :endDate
			""")
	BigDecimal sumActualCostByStatusAndResolvedDateBetween(
			@Param("status") RepairStatus status,
			@Param("startDate") LocalDate startDate,
			@Param("endDate") LocalDate endDate
	);
}
