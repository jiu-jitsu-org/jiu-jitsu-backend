package com.jiujitsu.api.domain.statistics.dto;

import java.util.List;

public record UserStatsResponse(
        long totalUsers,
        double commentAuthorRate,       // 댓글 작성률 (0~100, 소수점 2자리)
        List<DailyCount> dailySignups,  // 최근 30일 일별 신규 가입
        List<MonthlyCount> monthlySignups // 최근 12개월 월별 신규 가입
) {
    public record DailyCount(String date, long count) {}     // date: "YYYY-MM-DD"
    public record MonthlyCount(String month, long count) {}  // month: "YYYY-MM"
}
