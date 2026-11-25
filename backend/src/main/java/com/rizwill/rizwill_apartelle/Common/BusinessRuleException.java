package com.rizwill.rizwill_apartelle.Common;

import java.util.Collections;
import java.util.Map;

import org.springframework.http.HttpStatus;

public class BusinessRuleException extends RuntimeException {

	private final String code;
	private final HttpStatus status;
	private final Map<String, Object> details;

	public BusinessRuleException(String code, String message, HttpStatus status, Map<String, Object> details) {
		super(message);
		this.code = code;
		this.status = status != null ? status : HttpStatus.valueOf(422);
		this.details = details != null ? Collections.unmodifiableMap(details) : Map.of();
	}

	public BusinessRuleException(String code, String message, HttpStatus status) {
		this(code, message, status, Map.of());
	}

	public BusinessRuleException(String code, String message) {
		this(code, message, HttpStatus.valueOf(422), Map.of());
	}

	public BusinessRuleException(String code, String message, Map<String, Object> details) {
		this(code, message, HttpStatus.CONFLICT, details);
	}

	public static BusinessRuleException conflict(String code, String message) {
		return new BusinessRuleException(code, message, HttpStatus.CONFLICT, Map.of());
	}

	public static BusinessRuleException conflict(String code, String message, Map<String, Object> details) {
		return new BusinessRuleException(code, message, HttpStatus.CONFLICT, details);
	}

	public static BusinessRuleException unprocessable(String code, String message) {
		return new BusinessRuleException(code, message, HttpStatus.valueOf(422), Map.of());
	}

	public static BusinessRuleException unprocessable(String code, String message, Map<String, Object> details) {
		return new BusinessRuleException(code, message, HttpStatus.valueOf(422), details);
	}

	public static BusinessRuleException badRequest(String code, String message) {
		return new BusinessRuleException(code, message, HttpStatus.BAD_REQUEST, Map.of());
	}

	public static BusinessRuleException forbidden(String code, String message) {
		return new BusinessRuleException(code, message, HttpStatus.FORBIDDEN, Map.of());
	}

	public static BusinessRuleException unauthorized(String code, String message) {
		return new BusinessRuleException(code, message, HttpStatus.UNAUTHORIZED, Map.of());
	}

	public String getCode() {
		return code;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public Map<String, Object> getDetails() {
		return details;
	}
}
