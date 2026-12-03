package com.jiujitsu.api.domain.competition.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(description = "연결 글 대회 변경 요청")
public record LinkedPostReassignRequest(
        @Schema(description = "변경할 대회 ID", required = true)
        @NotNull Long targetCompetitionId
) {
}
