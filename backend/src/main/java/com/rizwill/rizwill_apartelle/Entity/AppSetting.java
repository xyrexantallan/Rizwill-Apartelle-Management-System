package com.rizwill.rizwill_apartelle.Entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_settings")
public class AppSetting {

	@Id
	@Column(name = "setting_key", nullable = false, length = 100)
	private String settingKey;

	@Column(name = "setting_value", nullable = false, length = 500)
	private String settingValue;

	@Column(length = 500)
	private String description;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	public AppSetting() {
	}

	public AppSetting(String settingKey, String settingValue, String description, Instant updatedAt) {
		this.settingKey = settingKey;
		this.settingValue = settingValue;
		this.description = description;
		this.updatedAt = updatedAt;
	}

	@PrePersist
	@PreUpdate
	void touch() {
		this.updatedAt = Instant.now();
	}

	public String getSettingKey() {
		return settingKey;
	}

	public void setSettingKey(String settingKey) {
		this.settingKey = settingKey;
	}

	public String getSettingValue() {
		return settingValue;
	}

	public void setSettingValue(String settingValue) {
		this.settingValue = settingValue;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}
}
