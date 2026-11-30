package com.jiujitsu.api.domain.setting.dto;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

public record AppSettingUpdateRequest(
        @NotNull(message = "settings 필드가 필요합니다.")
        Map<String, String> settings
) {}
