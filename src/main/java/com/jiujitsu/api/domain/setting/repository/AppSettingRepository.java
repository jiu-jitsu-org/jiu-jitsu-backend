package com.jiujitsu.api.domain.setting.repository;

import com.jiujitsu.api.domain.setting.entity.AppSetting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppSettingRepository extends JpaRepository<AppSetting, String> {
}
