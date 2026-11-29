package com.jiujitsu.api.domain.community.report.mapper;

import com.jiujitsu.api.domain.community.report.dto.AdminReportListResponse;
import com.jiujitsu.api.domain.community.report.entity.ContentStatus;
import com.jiujitsu.api.domain.community.report.entity.Report;
import com.jiujitsu.api.domain.user.entity.User;
import org.springframework.stereotype.Component;

@Component
public class ReportMapper {

    public AdminReportListResponse toAdminListResponse(Report report,
                                                       String targetPreview,
                                                       long totalReportCount,
                                                       ContentStatus contentStatus,
                                                       Long authorUserId,
                                                       String authorNickname) {
        User reporter = report.getCreatedBy();
        return new AdminReportListResponse(
                report.getId(),
                report.getReportType(),
                report.getTargetId(),
                truncate(targetPreview, 100),
                reporter != null ? reporter.getId() : null,
                reporter != null ? reporter.getNickname() : null,
                authorUserId,
                authorNickname,
                report.getReason(),
                report.getDetail(),
                totalReportCount,
                contentStatus,
                report.getCreatedAt()
        );
    }

    private String truncate(String text, int maxLength) {
        if (text == null) return null;
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }
}
