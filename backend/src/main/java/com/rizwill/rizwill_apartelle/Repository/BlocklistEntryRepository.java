package com.rizwill.rizwill_apartelle.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;

public interface BlocklistEntryRepository extends JpaRepository<BlocklistEntry, Long>, JpaSpecificationExecutor<BlocklistEntry> {

	@Override
	@EntityGraph(attributePaths = {"createdBy", "liftedBy"})
	Page<BlocklistEntry> findAll(Specification<BlocklistEntry> spec, Pageable pageable);

	@Modifying(flushAutomatically = true)
	@Query("""
			UPDATE BlocklistEntry b
			SET b.status = :expiredStatus,
			    b.updatedAt = :now
			WHERE b.status = :activeStatus
			  AND b.permanent = false
			  AND b.expiresAt < :today
			""")
	int markExpiredEntries(
			@Param("activeStatus") BlocklistStatus activeStatus,
			@Param("expiredStatus") BlocklistStatus expiredStatus,
			@Param("today") LocalDate today,
			@Param("now") Instant now
	);

	List<BlocklistEntry> findByStatusAndPermanentFalseAndExpiresAtBefore(BlocklistStatus status, LocalDate date);

	List<BlocklistEntry> findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus status);

	boolean existsByStatusAndContactNumber(BlocklistStatus status, String contactNumber);

	boolean existsByStatusAndContactNumberAndIdNot(BlocklistStatus status, String contactNumber, Long id);

	boolean existsByStatusAndNormalizedName(BlocklistStatus status, String normalizedName);

	boolean existsByStatusAndNormalizedNameAndIdNot(BlocklistStatus status, String normalizedName, Long id);
}
