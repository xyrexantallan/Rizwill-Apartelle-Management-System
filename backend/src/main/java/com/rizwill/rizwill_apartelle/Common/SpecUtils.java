package com.rizwill.rizwill_apartelle.Common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import com.rizwill.rizwill_apartelle.RizwillApartelleApplication;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;

public final class SpecUtils {

	private SpecUtils() {
	}

	public static void validateDateRange(LocalDate from, LocalDate to) {
		validateDateRange(from, to, "Start date must be on or before end date.");
	}

	public static void validateDateRange(LocalDate from, LocalDate to, String message) {
		if (from != null && to != null && from.isAfter(to)) {
			throw BusinessRuleException.unprocessable("INVALID_DATE_RANGE", message);
		}
	}

	public static final char LIKE_ESCAPE_CHAR = '\\';

	public static String escapeLike(String value) {
		return value
				.replace("\\", "\\\\")
				.replace("%", "\\%")
				.replace("_", "\\_");
	}

	public static String likePattern(String query) {
		return "%" + escapeLike(query.trim().toLowerCase(Locale.ROOT)) + "%";
	}

	public static Predicate likePattern(CriteriaBuilder cb, Expression<String> expr, String pattern) {
		return cb.like(expr, pattern, LIKE_ESCAPE_CHAR);
	}

	public static Predicate likeLowerPattern(CriteriaBuilder cb, Expression<String> expr, String pattern) {
		return cb.like(cb.lower(expr), pattern, LIKE_ESCAPE_CHAR);
	}

	public static void addEqualIfPresent(List<Predicate> predicates, CriteriaBuilder cb, Expression<?> expr, Object value) {
		if (value != null) {
			predicates.add(cb.equal(expr, value));
		}
	}

	public static void addTrimmedEqualIfPresent(
			List<Predicate> predicates,
			CriteriaBuilder cb,
			Expression<String> expr,
			String value
	) {
		if (value != null && !value.isBlank()) {
			predicates.add(cb.equal(expr, value.trim()));
		}
	}

	public static void addLocalDateRange(
			List<Predicate> predicates,
			CriteriaBuilder cb,
			Expression<LocalDate> expr,
			LocalDate from,
			LocalDate to
	) {
		if (from != null) {
			predicates.add(cb.greaterThanOrEqualTo(expr, from));
		}
		if (to != null) {
			predicates.add(cb.lessThanOrEqualTo(expr, to));
		}
	}

	public static void addLocalDateTimeRange(
			List<Predicate> predicates,
			CriteriaBuilder cb,
			Expression<LocalDateTime> expr,
			LocalDate from,
			LocalDate to
	) {
		if (from != null) {
			predicates.add(cb.greaterThanOrEqualTo(expr, from.atStartOfDay()));
		}
		if (to != null) {
			predicates.add(cb.lessThan(expr, to.plusDays(1).atStartOfDay()));
		}
	}

	public static void addManilaInstantRange(
			List<Predicate> predicates,
			CriteriaBuilder cb,
			Expression<Instant> expr,
			LocalDate from,
			LocalDate to
	) {
		if (from != null) {
			predicates.add(cb.greaterThanOrEqualTo(expr, from.atStartOfDay(RizwillApartelleApplication.MANILA_ZONE).toInstant()));
		}
		if (to != null) {
			predicates.add(cb.lessThan(expr, to.plusDays(1).atStartOfDay(RizwillApartelleApplication.MANILA_ZONE).toInstant()));
		}
	}

	@SafeVarargs
	public static void addLikeAny(
			List<Predicate> predicates,
			CriteriaBuilder cb,
			String search,
			Expression<String>... exprs
	) {
		if (search == null || search.isBlank() || exprs.length == 0) {
			return;
		}
		String pattern = likePattern(search);
		Predicate[] ors = new Predicate[exprs.length];
		for (int i = 0; i < exprs.length; i++) {
			ors[i] = cb.like(cb.lower(exprs[i]), pattern, LIKE_ESCAPE_CHAR);
		}
		predicates.add(cb.or(ors));
	}

	public static Predicate toPredicate(CriteriaBuilder cb, List<Predicate> predicates) {
		return cb.and(predicates.toArray(new Predicate[0]));
	}
}
