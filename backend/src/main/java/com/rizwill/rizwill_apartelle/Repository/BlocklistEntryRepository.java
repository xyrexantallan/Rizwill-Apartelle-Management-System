package com.rizwill.rizwill_apartelle.Repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import com.rizwill.rizwill_apartelle.Entity.BlocklistEntry;
import com.rizwill.rizwill_apartelle.Entity.BlocklistStatus;

public interface BlocklistEntryRepository extends JpaRepository<BlocklistEntry, Long>, JpaSpecificationExecutor<BlocklistEntry> {

	List<BlocklistEntry> findByStatusAndPermanentFalseAndExpiresAtBefore(BlocklistStatus status, LocalDate date);

	List<BlocklistEntry> findByStatusOrderByCreatedAtDescIdDesc(BlocklistStatus status);

	boolean existsByStatusAndContactNumber(BlocklistStatus status, String contactNumber);

	boolean existsByStatusAndContactNumberAndIdNot(BlocklistStatus status, String contactNumber, Long id);

	boolean existsByStatusAndNormalizedName(BlocklistStatus status, String normalizedName);

	boolean existsByStatusAndNormalizedNameAndIdNot(BlocklistStatus status, String normalizedName, Long id);
}
