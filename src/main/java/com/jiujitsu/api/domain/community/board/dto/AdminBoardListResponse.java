package com.jiujitsu.api.domain.community.board.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "어드민 게시물 목록 항목")
public record AdminBoardListResponse(
        @Schema(description = "게시글 ID") Long boardId,
        @Schema(description = "content ID (신고 targetId와 일치)") Long contentId,
        @Schema(description = "카테고리 ID") Long categoryId,
        @Schema(description = "카테고리명") String categoryName,
        @Schema(description = "제목") String title,
        @Schema(description = "본문 미리보기 (최대 100자)") String bodyPreview,
        @Schema(description = "작성자 user ID") Long authorUserId,
        @Schema(description = "작성자 닉네임") String authorNickname,
        @Schema(description = "신고 수 (이 게시글에 접수된 총 신고 건수)") long reportCount,
        @Schema(description = "댓글 수") long commentCount,
        @Schema(description = "조회 수") long viewCount,
        @Schema(description = "숨김 여부") boolean isHidden,
        @Schema(description = "작성일") LocalDateTime createdAt
) {
}
