package com.rizwill.rizwill_apartelle.Repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.rizwill.rizwill_apartelle.Entity.Tenant;
import com.rizwill.rizwill_apartelle.Entity.TenantStatus;

public interface TenantRepository extends JpaRepository<Tenant, Long>, JpaSpecificationExecutor<Tenant> {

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

	@Query("select t from Tenant t left join fetch t.room r where t.status = :status")
	List<Tenant> findByStatusWithRoom(@Param("status") TenantStatus status);
}
