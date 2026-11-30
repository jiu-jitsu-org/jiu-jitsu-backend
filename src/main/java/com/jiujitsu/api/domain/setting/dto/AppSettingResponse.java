package com.jiujitsu.api.domain.setting.dto;

import com.jiujitsu.api.domain.setting.entity.AppSetting;

import java.time.LocalDateTime;

public record AppSettingResponse(
        String key,
        String value,
        LocalDateTime updatedAt,
        String updatedBy
) {
    public static AppSettingResponse from(AppSetting s) {
        return new AppSettingResponse(
                s.getKey(),
                s.getValue(),
                s.getUpdatedAt(),
                s.getUpdatedBy() != null ? s.getUpdatedBy().getName() : null
        );
    }
}
