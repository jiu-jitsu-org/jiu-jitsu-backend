package com.jiujitsu.api.domain.community.comment.dto;

import com.jiujitsu.api.domain.community.comment.entity.CommunityComments;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "등록된 댓글 수정 요청")
public record CommunityCommentsUpdateRequest(
        @Schema(description = "수정할 댓글 ID", example = "")
        Long id,
        @Size(max = CommunityComments.BODY_MAX_LENGTH, message = "댓글은 최대 1,000자까지 입력할 수 있습니다.")
        @Schema(description = "댓글 내용. 최대 1,000자 (글자 수 = Java String.length())", example = "")
        String body
) {
}
