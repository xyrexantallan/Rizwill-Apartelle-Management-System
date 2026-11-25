package com.rizwill.rizwill_apartelle.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import com.rizwill.rizwill_apartelle.Entity.AppSetting;

public interface AppSettingRepository extends JpaRepository<AppSetting, String> {
}
