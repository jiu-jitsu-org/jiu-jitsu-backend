package com.jiujitsu.api.domain.statistics.controller;

import com.jiujitsu.api.domain.statistics.dto.*;
import com.jiujitsu.api.domain.statistics.service.AdminStatsService;
import com.jiujitsu.api.global.exception.annotation.CommonApiResponses;
import com.jiujitsu.api.global.security.annotation.AdminOnly;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

@Tag(name = "admin-stats-controller", description = "관리자 통계 분석 API")
@CommonApiResponses
@AdminOnly
@RestController
@RequestMapping("/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

    private final AdminStatsService adminStatsService;

    @Operation(
            summary = "유저 지표",
            description = "총 가입자 수, 댓글 작성률, 최근 30일 일별·최근 12개월 월별 신규 가입 수를 반환합니다."
    )
    @GetMapping("/users")
    public UserStatsResponse getUserStats() {
        return adminStatsService.getUserStats();
    }

    @Operation(
            summary = "밸런스 게임 통계",
            description = "전체 투표 수와 최근 30일 일별 투표 수를 반환합니다."
    )
    @GetMapping("/balance-game")
    public BalanceGameStatsResponse getBalanceGameStats() {
        return adminStatsService.getBalanceGameStats();
    }

    @Operation(
            summary = "대회 통계",
            description = "공개 대회를 최신 개최일 순으로 페이징 조회합니다. "
                    + "각 대회의 관심 수, 조회 수, 연결된 글 수, 마감 알림 발송 수신자 수를 함께 반환합니다."
    )
    @GetMapping("/competitions")
    public Page<CompetitionStatItem> getCompetitionStats(
            @PageableDefault(size = 20, sort = "openDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return adminStatsService.getCompetitionStats(pageable);
    }

    @Operation(
            summary = "커뮤니티 통계",
            description = "기간 내 검색 횟수, 카테고리별 조회 수, 많이 검색된 키워드, 0건 검색어를 반환합니다. "
                    + "days=28이면 최근 28일 기준."
    )
    @GetMapping("/community")
    public CommunityStatsResponse getCommunityStats(
            @Parameter(description = "집계 기간(일). 기본 28") @RequestParam(defaultValue = "28") int days,
            @Parameter(description = "키워드 최대 개수. 기본 50") @RequestParam(defaultValue = "50") int keywordLimit
    ) {
        return adminStatsService.getCommunityStats(days, keywordLimit);
    }
}
