package com.jiujitsu.api.domain.community.board.dto;

import com.jiujitsu.api.domain.file.dto.ImageInfo;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "어드민 게시물 상세")
public record AdminBoardDetailResponse(
        @Schema(description = "게시글 ID") Long boardId,
        @Schema(description = "content ID (신고 targetId와 일치)") Long contentId,
        @Schema(description = "카테고리 ID") Long categoryId,
        @Schema(description = "카테고리명") String categoryName,
        @Schema(description = "제목") String title,
        @Schema(description = "본문 전체") String body,
        @Schema(description = "작성자 user ID") Long authorUserId,
        @Schema(description = "작성자 닉네임") String authorNickname,
        @Schema(description = "신고 수") long reportCount,
        @Schema(description = "댓글 수") long commentCount,
        @Schema(description = "조회 수") long viewCount,
        @Schema(description = "숨김 여부") boolean isHidden,
        @Schema(description = "이미지 목록") List<ImageInfo> imageList,
        @Schema(description = "태그 목록") List<String> tags,
        @Schema(description = "연결 대회 ID (없으면 null)", nullable = true) Long competitionId,
        @Schema(description = "작성일") LocalDateTime createdAt,
        @Schema(description = "수정일") LocalDateTime updatedAt
) {
}
