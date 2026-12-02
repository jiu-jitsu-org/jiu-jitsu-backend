package com.jiujitsu.api.domain.dashboard.dto;

public record AdminDashboardResponse(
        long todayNewUsers,
        long totalUsers,
        long pendingReportCount,
        long todayBalanceGameVoteCount,
        long pendingPreCheckCount,
        long pendingInfoReportCount,
        long linkTaskCount,
        long crawlFailureCount
) {
}
