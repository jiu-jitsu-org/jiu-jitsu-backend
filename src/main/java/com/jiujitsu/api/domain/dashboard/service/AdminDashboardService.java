package com.jiujitsu.api.domain.dashboard.service;

import com.jiujitsu.api.domain.community.balance_game.repository.BalanceGameVoteRepository;
import com.jiujitsu.api.domain.community.report.repository.ReportRepository;
import com.jiujitsu.api.domain.competition.entity.LinkCandidateStatus;
import com.jiujitsu.api.domain.competition.entity.NotificationPreCheckStatus;
import com.jiujitsu.api.domain.competition.repository.CompetitionInfoReportRepository;
import com.jiujitsu.api.domain.competition.repository.CompetitionLinkRepository;
import com.jiujitsu.api.domain.competition.repository.CrawlRunRepository;
import com.jiujitsu.api.domain.competition.repository.NotificationPreCheckRepository;
import com.jiujitsu.api.domain.competition.repository.StatusLinkCandidateRepository;
import com.jiujitsu.api.domain.dashboard.dto.AdminDashboardResponse;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminDashboardService {

    private final UserRepository userRepository;
    private final BalanceGameVoteRepository balanceGameVoteRepository;
    private final ReportRepository reportRepository;
    private final NotificationPreCheckRepository notificationPreCheckRepository;
    private final CompetitionInfoReportRepository competitionInfoReportRepository;
    private final StatusLinkCandidateRepository statusLinkCandidateRepository;
    private final CompetitionLinkRepository competitionLinkRepository;
    private final CrawlRunRepository crawlRunRepository;

    public AdminDashboardResponse getDashboard() {
        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrow = today.plusDays(1).atStartOfDay();

        long todayNewUsers = userRepository.countSignupsBetween(UserStatus.DELETED, todayStart, tomorrow);
        long totalUsers = userRepository.countByStatusNot(UserStatus.DELETED);

        // 신고 미처리 건수 — 현재 숨김 처리된 게시글·댓글의 신고 대상 수
        long pendingReportCount = reportRepository.countHiddenBoardReports()
                + reportRepository.countHiddenCommentReports();

        long todayBalanceGameVoteCount = balanceGameVoteRepository.countVotesBetween(todayStart, tomorrow);

        // 알림 전 확인 남은 대회 수 — 내일 마감 대상 중 아직 확인 전인 항목
        long pendingPreCheckCount = notificationPreCheckRepository.countByStatusAndDeadlineDate(
                NotificationPreCheckStatus.PENDING, today.plusDays(1));

        long pendingInfoReportCount = competitionInfoReportRepository.countUnresolved();

        // 링크 할 일 수 — 새 링크·새 주소 후보(PENDING) + 링크 확인(checkNeededReason != null)
        long linkTaskCount = statusLinkCandidateRepository.countByStatus(LinkCandidateStatus.PENDING)
                + competitionLinkRepository.countWithCheckNeeded();

        long crawlFailureCount = crawlRunRepository.countUnreportedFailureSites();

        return new AdminDashboardResponse(
                todayNewUsers,
                totalUsers,
                pendingReportCount,
                todayBalanceGameVoteCount,
                pendingPreCheckCount,
                pendingInfoReportCount,
                linkTaskCount,
                crawlFailureCount
        );
    }
}
