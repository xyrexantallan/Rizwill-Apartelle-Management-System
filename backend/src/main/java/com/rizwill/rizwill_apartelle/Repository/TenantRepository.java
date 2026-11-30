package com.rizwill.rizwill_apartelle.Repository;

import java.util.List;
import java.util.Optional;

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
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

public interface TenantRepository extends JpaRepository<Tenant, Long>, JpaSpecificationExecutor<Tenant> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from Tenant t where t.id = :id")
	Optional<Tenant> findByIdForUpdate(@Param("id") Long id);

	@Override
	@EntityGraph(attributePaths = {"room"})
	Page<Tenant> findAll(Specification<Tenant> spec, Pageable pageable);

	long countByRoomIdAndStatus(Long roomId, TenantStatus status);

	List<Tenant> findByRoomIdAndStatus(Long roomId, TenantStatus status);

	List<Tenant> findByRoomIdAndStatusOrderByFullNameAsc(Long roomId, TenantStatus status);

	List<Tenant> findByRoomId(Long roomId);

	List<Tenant> findByStatus(TenantStatus status);

	List<Tenant> findByStatusOrderByFullNameAsc(TenantStatus status);

	long countByStatus(TenantStatus status);

	boolean existsByContactNumberAndStatus(String contactNumber, TenantStatus status);

	boolean existsByContactNumberAndStatusAndIdNot(String contactNumber, TenantStatus status, Long id);

	boolean existsByNormalizedNameAndContactNumberAndStatus(String normalizedName, String contactNumber, TenantStatus status);

	boolean existsByNormalizedNameAndContactNumberAndStatusAndIdNot(String normalizedName, String contactNumber, TenantStatus status, Long id);

	List<Tenant> findByNormalizedNameAndStatus(String normalizedName, TenantStatus status);

	@Query("select t.room.id, count(t) from Tenant t where t.status = :status and t.room is not null group by t.room.id")
	List<Object[]> countByRoomGroupedAndStatus(@Param("status") TenantStatus status);

	@Query("""
			select t from Tenant t
			left join fetch t.room r
			where (:status is null or t.status = :status)
			order by t.fullName asc, t.id asc
			""")
	List<Tenant> findAllForOptions(@Param("status") TenantStatus status);

	@Query("select t from Tenant t left join fetch t.room r where t.status = :status order by t.fullName asc, t.id asc")
	List<Tenant> findByStatusWithRoom(@Param("status") TenantStatus status);
}
