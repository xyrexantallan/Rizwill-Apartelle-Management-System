package com.rizwill.rizwill_apartelle.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.rizwill.rizwill_apartelle.Entity.VisitorEntryStatus;
import com.rizwill.rizwill_apartelle.Entity.VisitorLog;

public interface VisitorLogRepository extends JpaRepository<VisitorLog, Long>, JpaSpecificationExecutor<VisitorLog> {

	long countByMatchedBlocklistEntryIdAndStatus(Long entryId, VisitorEntryStatus status);

	@Query("""
			SELECT v.matchedBlocklistEntry.id, COUNT(v)
			FROM VisitorLog v
			WHERE v.matchedBlocklistEntry.id IN :entryIds
			  AND v.status = :status
			GROUP BY v.matchedBlocklistEntry.id
			""")
	List<Object[]> countByMatchedBlocklistEntryIdsAndStatus(
			@Param("entryIds") Collection<Long> entryIds,
			@Param("status") VisitorEntryStatus status
	);

	boolean existsByContactNumberAndStatusAndTimeOutIsNull(String contactNumber, VisitorEntryStatus status);

	boolean existsByContactNumberAndStatusAndTimeOutIsNullAndIdNot(String contactNumber, VisitorEntryStatus status, Long id);

	boolean existsByNormalizedNameAndStatusAndTimeOutIsNull(String normalizedName, VisitorEntryStatus status);

	boolean existsByNormalizedNameAndStatusAndTimeOutIsNullAndIdNot(String normalizedName, VisitorEntryStatus status, Long id);

	long countByStatusAndTimeInGreaterThanEqualAndTimeInLessThan(
			VisitorEntryStatus status,
			LocalDateTime startInclusive,
			LocalDateTime endExclusive
	);

	long countByStatusAndTimeOutIsNull(VisitorEntryStatus status);

	long countByStatusAndTimeOutIsNullAndTimeInBefore(VisitorEntryStatus status, LocalDateTime before);

	@Query("""
			SELECT v
			FROM VisitorLog v
			WHERE LOWER(v.visitorName) LIKE :rawPattern
			   OR (:normPattern IS NOT NULL AND v.normalizedName LIKE :normPattern)
			   OR (:phonePattern IS NOT NULL AND v.contactNumber IS NOT NULL AND v.contactNumber LIKE :phonePattern)
			ORDER BY v.timeIn DESC, v.id DESC
			""")
	List<VisitorLog> findMatchingForSuggestions(
			@Param("rawPattern") String rawPattern,
			@Param("normPattern") String normPattern,
			@Param("phonePattern") String phonePattern
	);

	@Query("""
			SELECT COUNT(v)
			FROM VisitorLog v
			WHERE v.status = :status
			  AND (v.normalizedName = :normName OR (:phone IS NOT NULL AND v.contactNumber = :phone))
			""")
	long countByStatusAndNormalizedNameOrContactNumber(
			@Param("status") VisitorEntryStatus status,
			@Param("normName") String normName,
			@Param("phone") String phone
	);
}
