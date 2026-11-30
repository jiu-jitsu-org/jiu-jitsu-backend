package com.jiujitsu.api.domain.setting.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BannedWordCreateRequest(
        @NotBlank(message = "금칙어를 입력해 주세요.")
        @Size(max = 100, message = "금칙어는 100자 이하여야 합니다.")
        String word
) {}
