package com.rizwill.rizwill_apartelle.Common;

import java.util.LinkedHashMap;
import java.util.Map;

public final class AuditMapBuilder {

	private final Map<String, Object> map = new LinkedHashMap<>();

	private AuditMapBuilder() {
	}

	public static AuditMapBuilder of() {
		return new AuditMapBuilder();
	}

	public AuditMapBuilder put(String key, Object value) {
		map.put(key, value);
		return this;
	}

	public AuditMapBuilder putIfNotNull(String key, Object value) {
		if (value != null) {
			map.put(key, value);
		}
		return this;
	}

	public Map<String, Object> build() {
		return map;
	}
}
