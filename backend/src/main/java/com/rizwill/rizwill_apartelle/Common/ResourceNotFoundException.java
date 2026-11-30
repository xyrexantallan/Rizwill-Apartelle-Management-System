package com.rizwill.rizwill_apartelle.Common;

import java.util.Optional;

public class ResourceNotFoundException extends RuntimeException {

	private final String code;

	public ResourceNotFoundException(String message) {
		super(message);
		this.code = "NOT_FOUND";
	}

	public ResourceNotFoundException(String code, String message) {
		super(message);
		this.code = code != null ? code : "NOT_FOUND";
	}

	public ResourceNotFoundException(String resourceName, Object id) {
		super(resourceName + " not found: " + id);
		this.code = "NOT_FOUND";
	}

	public String getCode() {
		return code;
	}

	public static <T> T requireFound(Optional<T> opt, String resourceName, Object id) {
		return opt.orElseThrow(() -> new ResourceNotFoundException(resourceName, id));
	}
}
