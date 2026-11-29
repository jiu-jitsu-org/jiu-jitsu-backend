package com.jiujitsu.api.domain.community.report.dto;

import com.jiujitsu.api.domain.community.report.entity.ContentStatus;
import com.jiujitsu.api.domain.community.report.entity.ReportReason;
import com.jiujitsu.api.domain.community.report.entity.ReportType;

import java.time.LocalDateTime;

public record AdminReportListResponse(
        Long reportId,
        ReportType reportType,
        Long targetId,
        String targetPreview,
        // 신고자
        Long reporterUserId,
        String reporterNickname,
        // 작성자 (게시글·댓글의 createdBy. USER 신고는 null)
        Long authorUserId,
        String authorNickname,
        // 사유
        ReportReason reason,
        String detail,
        // 신고 집계
        long totalReportCount,
        // 상태 (NORMAL·HIDDEN·DELETED. USER 신고는 null)
        ContentStatus contentStatus,
        // 신고일
        LocalDateTime createdAt
) {
}
