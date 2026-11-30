package com.jiujitsu.api.domain.setting.dto;

import com.jiujitsu.api.domain.setting.entity.BannedWord;

import java.time.LocalDateTime;

public record BannedWordResponse(
        Long id,
        String word,
        LocalDateTime createdAt,
        String createdBy
) {
    public static BannedWordResponse from(BannedWord bw) {
        return new BannedWordResponse(
                bw.getId(),
                bw.getWord(),
                bw.getCreatedAt(),
                bw.getCreatedBy() != null ? bw.getCreatedBy().getName() : null
        );
    }
}
