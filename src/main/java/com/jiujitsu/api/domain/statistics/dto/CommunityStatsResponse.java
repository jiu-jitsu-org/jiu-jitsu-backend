package com.jiujitsu.api.domain.statistics.dto;

import java.time.LocalDateTime;
import java.util.List;

public record CommunityStatsResponse(
        long totalSearchCount,                  // 조회 기간 총 검색 횟수 (결과 있는 검색)
        List<CategoryViewCount> categoryViews,  // 카테고리별 조회 수 (기간 내)
        List<TopKeyword> topSearchKeywords,     // 많이 검색된 키워드
        List<TopKeyword> topZeroResultKeywords  // 0건 검색어
) {
    public record CategoryViewCount(Long categoryId, String categoryName, long viewCount) {}

    public record TopKeyword(String keyword, long count, LocalDateTime lastSearchedAt) {}
}
