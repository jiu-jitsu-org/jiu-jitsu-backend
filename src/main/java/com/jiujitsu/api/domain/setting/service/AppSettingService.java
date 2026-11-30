package com.jiujitsu.api.domain.setting.service;

import com.jiujitsu.api.domain.admin.entity.Account;
import com.jiujitsu.api.domain.setting.entity.AppSetting;
import com.jiujitsu.api.domain.setting.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AppSettingService {

    private final AppSettingRepository appSettingRepository;

    public List<AppSetting> getAll() {
        return appSettingRepository.findAll();
    }

    @Transactional
    public List<AppSetting> update(Map<String, String> settings, Account operator) {
        for (Map.Entry<String, String> entry : settings.entrySet()) {
            AppSetting setting = appSettingRepository.findById(entry.getKey())
                    .orElse(new AppSetting(entry.getKey(), entry.getValue()));
            setting.update(entry.getValue(), operator);
            appSettingRepository.save(setting);
        }
        return appSettingRepository.findAll();
    }

    /** LocalDataInitializer 에서 기본값 시드에 사용 */
    @Transactional
    public void seedIfAbsent(String key, String defaultValue) {
        if (!appSettingRepository.existsById(key)) {
            appSettingRepository.save(new AppSetting(key, defaultValue));
        }
    }
}
