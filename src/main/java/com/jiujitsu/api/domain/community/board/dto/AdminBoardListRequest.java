package com.jiujitsu.api.domain.community.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "어드민 게시물 목록 조건")
public record AdminBoardListRequest(
        @Schema(description = "검색어 (제목·본문·태그 중 모든 단어 포함, 비어 있으면 전체)", example = "도장 강남")
        String keyword,
        @Schema(description = "카테고리 ID (미입력 시 전체)", example = "1")
        Long categoryId,
        @Schema(description = "상태 필터 (ALL·NORMAL·HIDDEN, 기본 ALL)", example = "ALL")
        AdminBoardStatus status
) {
    public AdminBoardStatus statusOrAll() {
        return status != null ? status : AdminBoardStatus.ALL;
    }
}
