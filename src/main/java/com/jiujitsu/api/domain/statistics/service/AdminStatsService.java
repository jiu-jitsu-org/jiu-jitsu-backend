package com.jiujitsu.api.domain.statistics.service;

import com.jiujitsu.api.domain.community.balance_game.repository.BalanceGameVoteRepository;
import com.jiujitsu.api.domain.community.board.dto.AdminSearchMissListRequest;
import com.jiujitsu.api.domain.community.board.repository.BoardCategoryViewLogRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardSearchLogRepository;
import com.jiujitsu.api.domain.community.board.service.BoardSearchMissService;
import com.jiujitsu.api.domain.community.comment.repository.CommunityCommentsRepository;
import com.jiujitsu.api.domain.competition.entity.Competition;
import com.jiujitsu.api.domain.competition.repository.CompetitionInterestRepository;
import com.jiujitsu.api.domain.competition.repository.CompetitionRepository;
import com.jiujitsu.api.domain.competition.repository.DeadlineNotificationRepository;
import com.jiujitsu.api.domain.statistics.dto.*;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminStatsService {

    private static final DateTimeFormatter DATE_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final UserRepository userRepository;
    private final CommunityCommentsRepository communityCommentsRepository;
    private final BalanceGameVoteRepository balanceGameVoteRepository;
    private final CompetitionRepository competitionRepository;
    private final CompetitionInterestRepository competitionInterestRepository;
    private final DeadlineNotificationRepository deadlineNotificationRepository;
    private final BoardRepository boardRepository;
    private final BoardCategoryViewLogRepository boardCategoryViewLogRepository;
    private final BoardSearchLogRepository boardSearchLogRepository;
    private final BoardSearchMissService boardSearchMissService;

    // ── 유저 지표 ─────────────────────────────────────────────────

    public UserStatsResponse getUserStats() {
        long totalUsers = userRepository.countByStatusNot(UserStatus.DELETED);

        // 댓글 작성률
        long commentAuthors = communityCommentsRepository.countDistinctAuthors();
        double commentAuthorRate = totalUsers == 0 ? 0.0
                : Math.round(commentAuthors * 10000.0 / totalUsers) / 100.0;

        // 일별 신규 가입 (최근 30일)
        LocalDateTime thirtyDaysAgo = LocalDate.now().minusDays(29).atStartOfDay();
        LocalDateTime tomorrow = LocalDate.now().plusDays(1).atStartOfDay();
        List<Object[]> rawDaily = userRepository.countDailySignups(UserStatus.DELETED, thirtyDaysAgo, tomorrow);
        List<UserStatsResponse.DailyCount> daily = toFilledDailyCounts(rawDaily, 30);

        // 월별 신규 가입 (최근 12개월)
        LocalDateTime twelveMonthsAgo = LocalDate.now().minusMonths(11).withDayOfMonth(1).atStartOfDay();
        List<Object[]> rawMonthly = userRepository.countMonthlySignups(UserStatus.DELETED, twelveMonthsAgo);
        List<UserStatsResponse.MonthlyCount> monthly = toFilledMonthlyCounts(rawMonthly, 12);

        return new UserStatsResponse(totalUsers, commentAuthorRate, daily, monthly);
    }

    // ── 밸런스 게임 통계 ──────────────────────────────────────────

    public BalanceGameStatsResponse getBalanceGameStats() {
        long totalVotes = balanceGameVoteRepository.count();

        LocalDateTime thirtyDaysAgo = LocalDate.now().minusDays(29).atStartOfDay();
        LocalDateTime tomorrow = LocalDate.now().plusDays(1).atStartOfDay();
        List<Object[]> rawDaily = balanceGameVoteRepository.countDailyVotes(thirtyDaysAgo, tomorrow);
        List<BalanceGameStatsResponse.DailyCount> daily = toFilledVoteDailyCounts(rawDaily, 30);

        return new BalanceGameStatsResponse(totalVotes, daily);
    }

    // ── 대회 통계 ─────────────────────────────────────────────────

    public Page<CompetitionStatItem> getCompetitionStats(Pageable pageable) {
        Page<Competition> competitions = competitionRepository.findPublishedForStats(pageable);
        List<Long> ids = competitions.stream().map(Competition::getId).toList();

        if (ids.isEmpty()) {
            return competitions.map(c -> toStatItem(c, 0, 0, 0));
        }

        Map<Long, Long> interestMap = toMap(competitionInterestRepository.countByCompetitionIds(ids));
        Map<Long, Long> linkedPostMap = toMap(boardRepository.countLinkedBoardsByCompetitionIds(ids));
        Map<Long, Long> notificationMap = toMap(deadlineNotificationRepository.sumSentRecipientsByCompetitionIds(ids));

        return competitions.map(c -> toStatItem(
                c,
                interestMap.getOrDefault(c.getId(), 0L),
                linkedPostMap.getOrDefault(c.getId(), 0L),
                notificationMap.getOrDefault(c.getId(), 0L)
        ));
    }

    private CompetitionStatItem toStatItem(Competition c, long interestCount, long linkedPostCount, long sentCount) {
        return new CompetitionStatItem(
                c.getId(), c.getName(), c.getOpenDate(),
                interestCount, c.getViewCount(), linkedPostCount, sentCount
        );
    }

    // ── 커뮤니티 통계 ─────────────────────────────────────────────

    public CommunityStatsResponse getCommunityStats(int days, int keywordLimit) {
        LocalDateTime from = LocalDate.now().minusDays(days - 1L).atStartOfDay();
        LocalDateTime to = LocalDate.now().plusDays(1).atStartOfDay();

        // 검색 횟수
        long totalSearch = boardSearchLogRepository.countBySearchedAtBetween(from, to);

        // 카테고리별 조회 수 — categoryName은 null (카테고리 이름 조회는 FE에서 처리)
        List<Object[]> rawCat = boardCategoryViewLogRepository.countByCategoryIdInPeriod(from, to);
        List<CommunityStatsResponse.CategoryViewCount> categoryViews = rawCat.stream()
                .map(r -> new CommunityStatsResponse.CategoryViewCount((Long) r[0], null, ((Number) r[1]).longValue()))
                .toList();

        // 검색어 (결과 있는)
        List<Object[]> rawSearch = boardSearchLogRepository.findTopKeywords(
                from, to, PageRequest.of(0, keywordLimit));
        List<CommunityStatsResponse.TopKeyword> topSearch = rawSearch.stream()
                .map(r -> new CommunityStatsResponse.TopKeyword(
                        (String) r[0], ((Number) r[1]).longValue(), (LocalDateTime) r[2]))
                .toList();

        // 0건 검색어 (기존 BoardSearchMiss 활용)
        var missReq = new com.jiujitsu.api.domain.community.board.dto.AdminSearchMissListRequest(
                LocalDate.now().minusDays(days - 1L), LocalDate.now(), keywordLimit);
        List<CommunityStatsResponse.TopKeyword> topZero = boardSearchMissService.getAdminList(missReq).stream()
                .map(m -> new CommunityStatsResponse.TopKeyword(m.keyword(), m.count(), m.lastSearchedAt()))
                .toList();

        return new CommunityStatsResponse(totalSearch, categoryViews, topSearch, topZero);
    }

    // ── 유틸 ─────────────────────────────────────────────────────

    private Map<Long, Long> toMap(List<Object[]> rows) {
        return rows.stream().collect(Collectors.toMap(
                r -> (Long) r[0],
                r -> ((Number) r[1]).longValue()
        ));
    }

    /** 쿼리 결과가 없는 날짜를 0으로 채워 최근 N일 목록 반환 */
    private List<UserStatsResponse.DailyCount> toFilledDailyCounts(List<Object[]> rows, int days) {
        Map<String, Long> map = new HashMap<>();
        for (Object[] r : rows) {
            String key = String.format("%04d-%02d-%02d",
                    ((Number) r[0]).intValue(), ((Number) r[1]).intValue(), ((Number) r[2]).intValue());
            map.put(key, ((Number) r[3]).longValue());
        }
        List<UserStatsResponse.DailyCount> result = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            String date = LocalDate.now().minusDays(i).format(DATE_FMT);
            result.add(new UserStatsResponse.DailyCount(date, map.getOrDefault(date, 0L)));
        }
        return result;
    }

    private List<UserStatsResponse.MonthlyCount> toFilledMonthlyCounts(List<Object[]> rows, int months) {
        Map<String, Long> map = new HashMap<>();
        for (Object[] r : rows) {
            String key = String.format("%04d-%02d",
                    ((Number) r[0]).intValue(), ((Number) r[1]).intValue());
            map.put(key, ((Number) r[2]).longValue());
        }
        List<UserStatsResponse.MonthlyCount> result = new ArrayList<>();
        for (int i = months - 1; i >= 0; i--) {
            String month = LocalDate.now().minusMonths(i).format(MONTH_FMT);
            result.add(new UserStatsResponse.MonthlyCount(month, map.getOrDefault(month, 0L)));
        }
        return result;
    }

    private List<BalanceGameStatsResponse.DailyCount> toFilledVoteDailyCounts(List<Object[]> rows, int days) {
        Map<String, Long> map = new HashMap<>();
        for (Object[] r : rows) {
            String key = String.format("%04d-%02d-%02d",
                    ((Number) r[0]).intValue(), ((Number) r[1]).intValue(), ((Number) r[2]).intValue());
            map.put(key, ((Number) r[3]).longValue());
        }
        List<BalanceGameStatsResponse.DailyCount> result = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            String date = LocalDate.now().minusDays(i).format(DATE_FMT);
            result.add(new BalanceGameStatsResponse.DailyCount(date, map.getOrDefault(date, 0L)));
        }
        return result;
    }
}
