package com.jiujitsu.api.domain.dashboard.controller;

import com.jiujitsu.api.domain.dashboard.dto.AdminDashboardResponse;
import com.jiujitsu.api.domain.dashboard.service.AdminDashboardService;
import com.jiujitsu.api.global.exception.annotation.CommonApiResponses;
import com.jiujitsu.api.global.security.annotation.AdminOnly;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "admin-dashboard-controller", description = "관리자 홈 대시보드 API")
@CommonApiResponses
@AdminOnly
@RestController
@RequestMapping("/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @Operation(
            summary = "홈 대시보드",
            description = "오늘 기준 주요 운영 수치를 한 번에 반환합니다.\n\n"
                    + "- `todayNewUsers`: 오늘 신규 가입 수\n"
                    + "- `totalUsers`: 전체 활성 회원 수 (탈퇴 제외)\n"
                    + "- `pendingReportCount`: 신고 미처리 건수 — 현재 숨김 처리된 게시글·댓글 중 신고가 접수된 대상 수\n"
                    + "- `todayBalanceGameVoteCount`: 오늘 밸런스 게임 참여 수\n"
                    + "- `pendingPreCheckCount`: 알림 전 확인 남은 대회 수 (내일 마감 대상 중 미확인)\n"
                    + "- `pendingInfoReportCount`: 미처리 대회 정보 제보 건수\n"
                    + "- `linkTaskCount`: 링크 할 일 수 (새 링크·새 주소 후보 + 링크 확인)\n"
                    + "- `crawlFailureCount`: 수집 실패 사이트 수 (전달 미완료)"
    )
    @GetMapping
    public AdminDashboardResponse getDashboard() {
        return adminDashboardService.getDashboard();
    }
}
