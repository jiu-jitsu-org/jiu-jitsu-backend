package com.jiujitsu.api.domain.statistics.dto;

import java.util.List;

public record BalanceGameStatsResponse(
        long totalVotes,                     // 전체 투표 수 (중복 포함)
        List<DailyCount> dailyVotes          // 최근 30일 일별 투표 수
) {
    public record DailyCount(String date, long count) {}  // date: "YYYY-MM-DD"
}
