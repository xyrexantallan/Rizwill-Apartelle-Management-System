package com.rizwill.rizwill_apartelle.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Enum.BlocklistStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BlocklistEntryRepository extends JpaRepository<BlocklistEntry, Long>, JpaSpecificationExecutor<BlocklistEntry> {

	@Override
	@EntityGraph(attributePaths = {"createdBy"})
	Page<BlocklistEntry> findAll(Specification<BlocklistEntry> spec, Pageable pageable);

	@Override
	@EntityGraph(attributePaths = {"createdBy"})
	Optional<BlocklistEntry> findById(Long id);

	@Modifying(flushAutomatically = true)
	@Query("""
			UPDATE BlocklistEntry b
			SET b.status = :expiredStatus
			WHERE b.status = :activeStatus
			  AND b.expiresAt IS NOT NULL
			  AND b.expiresAt < :today
			""")
	int markExpiredEntries(
			@Param("activeStatus") BlocklistStatus activeStatus,
			@Param("expiredStatus") BlocklistStatus expiredStatus,
			@Param("today") LocalDate today
	);

	List<BlocklistEntry> findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus status);

	boolean existsByStatusAndContactNumber(BlocklistStatus status, String contactNumber);

	boolean existsByStatusAndContactNumberAndIdNot(BlocklistStatus status, String contactNumber, Long id);
}
