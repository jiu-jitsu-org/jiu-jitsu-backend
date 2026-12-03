package com.jiujitsu.api.domain.competition.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "대회 연결 글 목록 항목")
public record AdminLinkedPostResponse(
        @Schema(description = "게시글 ID") Long boardId,
        @Schema(description = "제목") String title,
        @Schema(description = "작성자 user ID") Long authorId,
        @Schema(description = "작성자 닉네임") String authorNickname,
        @Schema(description = "작성일") LocalDateTime createdAt,
        @Schema(description = "댓글 수") long commentCount,
        @Schema(description = "좋아요 수") long likeCount,
        @Schema(description = "숨김 여부") boolean hidden
) {
}
