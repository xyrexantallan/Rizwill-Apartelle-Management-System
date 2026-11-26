package com.rizwill.rizwill_apartelle.Repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.Repository;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;

/**
 * Append-only repository for immutable AuditLog entries.
 * Intentionally omits delete and update-by-query operations.
 */
public interface AuditLogRepository extends Repository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

	AuditLog save(AuditLog auditLog);

	Optional<AuditLog> findById(Long id);

	List<AuditLog> findAll();

	List<AuditLog> findAll(Sort sort);

	Page<AuditLog> findAll(Pageable pageable);

	long count();
}
