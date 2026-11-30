package com.rizwill.rizwill_apartelle.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.rizwill.rizwill_apartelle.Common.PageResponse;
import com.rizwill.rizwill_apartelle.Common.SpecUtils;
import com.rizwill.rizwill_apartelle.Security.SecurityUtils;
import com.rizwill.rizwill_apartelle.Entity.User;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import com.rizwill.rizwill_apartelle.Entity.AuditAction;
import com.rizwill.rizwill_apartelle.Entity.AuditEntityType;
import com.rizwill.rizwill_apartelle.Entity.AuditLog;
import com.rizwill.rizwill_apartelle.Dto.AuditLogDto;
import com.rizwill.rizwill_apartelle.Repository.AuditLogRepository;

@Service
public class AuditService {

	private final AuditLogRepository auditLogRepository;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper, Clock clock) {
		this.auditLogRepository = auditLogRepository;
		this.objectMapper = objectMapper;
		this.clock = clock;
	}

	/**
	 * Records an immutable audit entry in the caller's active transaction so that
	 * the audit trail and the audited mutation commit or roll back atomically.
	 */
	@Transactional(propagation = Propagation.REQUIRED)
	public AuditLog record(
			User actor,
			AuditAction action,
			AuditEntityType entityType,
			Long entityId,
			String description,
			Object oldValues,
			Object newValues
	) {
		User effectiveActor = actor != null ? actor : SecurityUtils.currentUser();
		AuditLog entry = new AuditLog(
				effectiveActor,
				effectiveActor.getFullName(),
				effectiveActor.getRole(),
				action,
				entityType,
				entityId,
				description,
				toJson(oldValues),
				toJson(newValues),
				clock.instant()
		);
		return auditLogRepository.save(entry);
	}

	@Transactional(propagation = Propagation.REQUIRED)
	public AuditLog record(
			AuditAction action,
			AuditEntityType entityType,
			Long entityId,
			String description,
			Object oldValues,
			Object newValues
	) {
		return record(SecurityUtils.currentUser(), action, entityType, entityId, description, oldValues, newValues);
	}

	@Transactional(readOnly = true)
	public PageResponse<AuditLogDto> search(
			Long userId,
			AuditAction action,
			AuditEntityType entityType,
			LocalDate dateFrom,
			LocalDate dateTo,
			String search,
			Pageable pageable
	) {
		SpecUtils.validateDateRange(dateFrom, dateTo);
		Specification<AuditLog> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("performedBy").get("id"), userId);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("action"), action);
			SpecUtils.addEqualIfPresent(predicates, cb, root.get("entityType"), entityType);
			SpecUtils.addManilaInstantRange(predicates, cb, root.get("createdAt"), dateFrom, dateTo);
			SpecUtils.addLikeAny(
					predicates, cb, search,
					root.get("description"),
					root.get("performedByName"),
					root.get("oldValues"),
					root.get("newValues")
			);
			return SpecUtils.toPredicate(cb, predicates);
		};

		Page<AuditLog> page = auditLogRepository.findAll(spec, pageable);
		return PageResponse.from(page, AuditLogDto::from);
	}

	private String toJson(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof String s) {
			return s;
		}
		return objectMapper.writeValueAsString(value);
	}
}
