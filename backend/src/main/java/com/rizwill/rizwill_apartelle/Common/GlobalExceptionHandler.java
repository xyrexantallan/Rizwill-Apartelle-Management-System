package com.rizwill.rizwill_apartelle.Common;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	private final Clock clock;

	public GlobalExceptionHandler(Clock clock) {
		this.clock = clock;
	}

	@ExceptionHandler(BusinessRuleException.class)
	public ResponseEntity<ErrorResponse> handleBusinessRule(BusinessRuleException ex) {
		return build(ex.getStatus(), ex.getCode(), ex.getMessage(), Map.of(), ex.getDetails());
	}

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex) {
		return build(HttpStatus.NOT_FOUND, ex.getCode(), ex.getMessage(), Map.of(), Map.of());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
			fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Invalid value");
		}
		String message = fieldErrors.isEmpty()
				? "Validation failed."
				: fieldErrors.values().iterator().next();
		return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message, fieldErrors, Map.of());
	}

	@ExceptionHandler(ConstraintViolationException.class)
	public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
			String path = violation.getPropertyPath() != null ? violation.getPropertyPath().toString() : "value";
			fieldErrors.putIfAbsent(path, violation.getMessage());
		}
		return build(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Validation failed.", fieldErrors, Map.of());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex) {
		return build(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Invalid or malformed request body.", Map.of(), Map.of());
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
		String msg = "Invalid value for parameter '" + ex.getName() + "'.";
		return build(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", msg, Map.of(), Map.of());
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
		String msg = "Missing required parameter '" + ex.getParameterName() + "'.";
		return build(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER", msg, Map.of(), Map.of());
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
		return build(HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to perform this action.", Map.of(), Map.of());
	}

	@ExceptionHandler(AuthenticationException.class)
	public ResponseEntity<ErrorResponse> handleAuth(AuthenticationException ex) {
		return build(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required.", Map.of(), Map.of());
	}

	@ExceptionHandler({ ObjectOptimisticLockingFailureException.class, OptimisticLockException.class })
	public ResponseEntity<ErrorResponse> handleOptimisticLock(Exception ex) {
		return build(
				HttpStatus.CONFLICT,
				"CONCURRENT_MODIFICATION",
				"This record was modified by another user. Please refresh and try again.",
				Map.of(),
				Map.of()
		);
	}

	@ExceptionHandler({
			PessimisticLockingFailureException.class,
			PessimisticLockException.class,
			LockTimeoutException.class
	})
	public ResponseEntity<ErrorResponse> handlePessimisticLock(Exception ex) {
		log.warn("Lock acquisition conflict: {}", ex.getMessage());
		return build(
				HttpStatus.CONFLICT,
				"LOCK_CONFLICT",
				"This record is currently being updated by another request. Please try again.",
				Map.of(),
				Map.of()
		);
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
		log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
		return build(HttpStatus.CONFLICT, "DATA_CONFLICT", "Request conflicts with existing data.", Map.of(), Map.of());
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
		return build(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "HTTP method not allowed for this endpoint.", Map.of(), Map.of());
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex) {
		return build(HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested resource was not found.", Map.of(), Map.of());
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
		log.error("Unhandled exception", ex);
		return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "An unexpected error occurred.", Map.of(), Map.of());
	}

	private ResponseEntity<ErrorResponse> build(
			HttpStatus status,
			String code,
			String message,
			Map<String, String> fieldErrors,
			Map<String, Object> details
	) {
		ErrorResponse body = new ErrorResponse(
				status.value(),
				code,
				message,
				fieldErrors != null ? fieldErrors : Map.of(),
				details != null ? details : Map.of(),
				OffsetDateTime.now(clock)
		);
		return ResponseEntity.status(status).body(body);
	}
}
