package com.jiujitsu.api.domain.notice.service;

import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.board.service.BoardHideService;
import com.jiujitsu.api.domain.community.comment.entity.CommunityComments;
import com.jiujitsu.api.domain.community.comment.repository.CommentLikeRepository;
import com.jiujitsu.api.domain.community.comment.repository.CommunityCommentsRepository;
import com.jiujitsu.api.domain.community.content.repository.ContentLikeRepository;
import com.jiujitsu.api.domain.community.content.entity.Content;
import com.jiujitsu.api.domain.community.content.repository.ContentRepository;
import com.jiujitsu.api.domain.community.report.entity.ReportType;
import com.jiujitsu.api.domain.community.report.service.ReportService;
import com.jiujitsu.api.domain.competition.entity.Competition;
import com.jiujitsu.api.domain.competition.repository.CompetitionRepository;
import com.jiujitsu.api.domain.notice.dto.CompetitionNoticePromptRequest;
import com.jiujitsu.api.domain.notice.dto.BoardNoticeSettingResponse;
import com.jiujitsu.api.domain.notice.dto.NoticeListResponse;
import com.jiujitsu.api.domain.notice.dto.NoticeSettingRequest;
import com.jiujitsu.api.domain.notice.dto.NoticeSettingResponse;
import com.jiujitsu.api.domain.notice.entity.ContentNoticeSetting;
import com.jiujitsu.api.domain.notice.entity.Notice;
import com.jiujitsu.api.domain.notice.entity.UserNoticeSetting;
import com.jiujitsu.api.domain.notice.factory.NoticeFactory;
import com.jiujitsu.api.domain.notice.mapper.NoticeMapper;
import com.jiujitsu.api.domain.notice.repository.ContentNoticeSettingRepository;
import com.jiujitsu.api.domain.notice.repository.NoticeRepository;
import com.jiujitsu.api.domain.notice.repository.UserNoticeSettingRepository;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.service.AuthenticationFacade;
import com.jiujitsu.api.domain.user.service.UserBlockService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.fcm.entity.FcmPushType;
import com.jiujitsu.api.global.fcm.entity.PushActionType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional
public class NoticeService {
    private final NoticeRepository noticeRepository;
    private final NoticeFactory noticeFactory;
    private final AuthenticationFacade authenticationFacade;
    private final UserNoticeSettingRepository userNoticeSettingRepository;
    private final ContentNoticeSettingRepository contentNoticeSettingRepository;
    private final ContentRepository contentRepository;
    private final CommunityCommentsRepository communityCommentsRepository;
    private final BoardRepository boardRepository;
    private final UserBlockService userBlockService;
    private final BoardHideService boardHideService;
    private final ReportService reportService;
    private final CompetitionRepository competitionRepository;
    private final ContentLikeRepository contentLikeRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final Clock clock;

    /**
     * 안 읽은 알림 수 조회 (종 아이콘 dot 용)
     * - 일반 알림(좋아요 카드 제외)은 SQL COUNT, 좋아요 카드는 실제 좋아요 수 확인 후 합산
     */
    @Transactional(readOnly = true)
    public long getUnreadCount() {
        User user = authenticationFacade.getCurrentUser();
        Set<Long> excludedContentIds = getExcludedContentIds();
        List<Long> blockedUserIds = userBlockService.getBlockedUserIds();

        // 빈 컬렉션은 NOT IN 에서 의도치 않게 전체 매칭되는 것을 막기 위해 더미 값으로 대체
        Collection<Long> effectiveBlocked = blockedUserIds.isEmpty() ? List.of(-1L) : blockedUserIds;
        Collection<String> effectiveExcluded = excludedContentIds.isEmpty() ? List.of("-1") :
                excludedContentIds.stream().map(String::valueOf).toList();

        long regularCount = noticeRepository.countUnreadFiltered(
                user.getId(),
                effectiveBlocked,
                effectiveExcluded,
                PushActionType.COMPETITION_DETAIL
        );

        List<Notice> likeCards = noticeRepository.findUnreadLikeCards(
                user.getId(),
                effectiveBlocked,
                effectiveExcluded,
                likeCardCutoff()
        );

        return regularCount + countVisibleLikeCards(likeCards);
    }

    /** 좋아요 카드 중 실제 좋아요 수가 1개 이상인 카드 수 (취소돼 0개인 카드는 뺀다) */
    private long countVisibleLikeCards(List<Notice> likeCards) {
        if (likeCards.isEmpty()) return 0L;
        List<Long> contentIds = likeCards.stream()
                .filter(n -> n.getPushType() == FcmPushType.CONTENTS_LIKE && n.getData() != null)
                .map(n -> Long.parseLong(n.getData())).distinct().toList();
        List<Long> commentIds = likeCards.stream()
                .filter(n -> n.getPushType() == FcmPushType.COMMENTS_LIKE && n.getRefId() != null)
                .map(Notice::getRefId).distinct().toList();
        LikeCounts counts = new LikeCounts(
                contentIds.isEmpty() ? Map.of() : toCountMap(contentLikeRepository.countContentLikeByContentIds(contentIds)),
                commentIds.isEmpty() ? Map.of() : toCountMap(commentLikeRepository.countGroupByCommentIds(commentIds))
        );
        return likeCards.stream().filter(n -> counts.of(n) > 0).count();
    }

    /**
     * 알림 목록 조회
     * - 차단·숨기기·신고 필터 적용
     * - 각 알림의 대상(게시글·댓글·대댓글) 삭제 여부를 deletedStatus 로 반환
     */
    @Transactional(readOnly = true)
    public List<NoticeListResponse> getNoticeList() {
        User user = authenticationFacade.getCurrentUser();
        Set<Long> excludedContentIds = getExcludedContentIds();
        List<Long> blockedUserIds = userBlockService.getBlockedUserIds();

        List<Notice> visible = noticeRepository.findByUserIdOrderByNotifiedAtDescIdDesc(user.getId())
                .stream()
                .filter(n -> isVisible(n, blockedUserIds, excludedContentIds))
                .toList();

        // 좋아요 카드: 지금 실제 좋아요 수로 제목을 만들고, 숨길 카드는 뺀다 (#196, LikeCounts#isHidden)
        LikeCounts likeCounts = loadLikeCounts(visible);
        LocalDateTime likeCardCutoff = likeCardCutoff();
        List<Notice> notices = visible.stream()
                .filter(n -> !likeCounts.isHidden(n, likeCardCutoff))
                .toList();

        // 존재하는 contentId 일괄 조회
        Set<Long> contentIds = notices.stream()
                .filter(n -> !isCompetitionNotice(n))
                .map(Notice::getData)
                .filter(Objects::nonNull)
                .map(Long::parseLong)
                .collect(Collectors.toSet());
        Set<Long> existingContentIds = contentIds.isEmpty()
                ? Set.of()
                : contentRepository.findAllById(contentIds).stream()
                        .map(Content::getId)
                        .collect(Collectors.toSet());

        // 존재하는 commentId(refId) 일괄 조회
        Set<Long> refIds = notices.stream()
                .map(Notice::getRefId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, CommunityComments> commentByRefId = refIds.isEmpty()
                ? Map.of()
                : communityCommentsRepository.findAllById(refIds).stream()
                        .collect(Collectors.toMap(CommunityComments::getId, c -> c));

        // body 계산용: contentId → 게시글 제목
        Map<Long, String> boardTitleByContentId = contentIds.isEmpty()
                ? Map.of()
                : boardRepository.findAllByContentIdIn(List.copyOf(contentIds)).stream()
                        .collect(Collectors.toMap(b -> b.getContent().getId(), Board::getTitle));

        // body 계산용: 내가 신고한 댓글은 미리보기를 비운다 — 댓글 목록에서 가려 보이는 댓글이 알림함에 원문으로 뜨지 않게 (#230)
        Set<Long> reportedCommentIds = new HashSet<>(reportService.getReportedTargetIds(ReportType.COMMENT));

        // 대회 알림: 지금 공개인 대회 id (없거나 미공개면 deletedStatus COMPETITION)
        Set<Long> competitionIds = notices.stream()
                .filter(NoticeService::isCompetitionNotice)
                .map(Notice::getData)
                .filter(Objects::nonNull)
                .map(Long::parseLong)
                .collect(Collectors.toSet());
        Set<Long> publishedCompetitionIds = competitionIds.isEmpty()
                ? Set.of()
                : competitionRepository.findAllByIdInAndPublishedTrue(competitionIds).stream()
                        .map(Competition::getId)
                        .collect(Collectors.toSet());

        return notices.stream()
                .map(n -> NoticeMapper.toNoticeListResponse(n,
                        n.isLikeCard() ? Notice.likeTitle(n.getPushType(), likeCounts.of(n)) : n.getTitle(),
                        isCompetitionNotice(n)
                                ? computeCompetitionDeletedStatus(n, publishedCompetitionIds)
                                : computeDeletedStatus(n, existingContentIds, commentByRefId),
                        computeBody(n, boardTitleByContentId, commentByRefId, reportedCommentIds)))
                .toList();
    }

    /**
     * 알림 모두 읽음 처리
     * - lastNoticeId 가 있으면 그 ID 이하의 알림만 읽음 처리 (화면에 보인 알림까지만)
     * - lastNoticeId 가 없으면 전체 읽음 처리
     */
    public Boolean readAllNotice(Long lastNoticeId) {
        User user = authenticationFacade.getCurrentUser();

        List<Notice> notices = lastNoticeId != null
                ? noticeRepository.findByUserIdAndIdLessThanEqual(user.getId(), lastNoticeId)
                : noticeRepository.findByUserId(user.getId());

        notices.forEach(Notice::setRead);
        return true;
    }

    /**
     * 글 · 밸런스 게임 상세를 열었을 때 그 콘텐츠에 대한 내 안 읽은 알림 읽음 처리 (#246)
     * - 어떤 길로 열었는지(푸시 · 피드 · 링크 · 알림함) 가리지 않음 — 봤으면 읽음
     * - 대회 마감 알림은 대상 아님 (대회 상세로 감)
     */
    public void readContentNotices(Long userId, Long contentId) {
        noticeRepository.markReadByUserIdAndContent(userId, String.valueOf(contentId),
                List.of(PushActionType.BOARD_DETAIL, PushActionType.BALANCE_DETAIL));
    }

    /**
     * 끝난 밸런스 게임의 결과를 봤을 때 그 판의 내 결과 알림 읽음 처리 (#291)
     * - 결과만 본 것이라 같은 판의 댓글 · 답글 · 좋아요 알림은 그대로 둔다 (상세를 열면 readContentNotices)
     */
    public void readBalanceResultNotice(Long userId, Long contentId) {
        noticeRepository.markReadByUserIdAndContentAndPushType(userId, String.valueOf(contentId), FcmPushType.BALANCE_RESULT);
    }

    /**
     * 알림 개별 읽음 처리
     */
    public Boolean readNotice(Long id) {
        User user = authenticationFacade.getCurrentUser();

        // 알림 조회
        Notice notice = noticeRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.NOTICE_NOT_FOUND));

        // 권한 체크
        if (!Objects.equals(user.getId(), notice.getUserId())) {
            throw new ErrorException(ErrorCode.PERMISSION_DENIED);
        }

        // 읽음 처리
        notice.setRead();
        return true;
    }

    /**
     * 알림 저장
     */
    public void saveNotice(Long userId, FcmPushType pushType, Map<String, String> pushData,
                           Long senderUserId, Long refId) {
        Notice notice = noticeFactory.createNotice(userId, pushType, pushData, senderUserId, refId);
        noticeRepository.save(notice);
    }

    /**
     * 알림 저장 — 제목·본문을 발송 지점이 정하는 알림 (대회 마감 · 밸런스 게임 결과 알림)
     */
    public void saveNoticeWithText(Long userId, FcmPushType pushType, Map<String, String> pushData, String title, String body) {
        noticeRepository.save(noticeFactory.createNotice(userId, pushType, pushData, null, null, title, body));
    }

    /**
     * 알림 수신동의여부 조회
     */
    public NoticeSettingResponse getNoticeSetting() {
        User user = authenticationFacade.getCurrentUser();
        return NoticeMapper.toNoticeSettingResponse(user.getUserNoticeSetting());
    }

    /**
     * 알림 수신동의여부 저장
     */
    public NoticeSettingResponse saveNoticeSetting(NoticeSettingRequest request) {
        User user = authenticationFacade.getCurrentUser();

        UserNoticeSetting userNoticeSetting = user.getUserNoticeSetting();
        userNoticeSetting.update(request);

        userNoticeSettingRepository.save(userNoticeSetting);

        return NoticeMapper.toNoticeSettingResponse(userNoticeSetting);
    }

    /**
     * 처음 관심 등록 때 관심 대회 알림 질문의 답 저장 (알림 받기 / 나중에). 물어봤음을 남겨 다시 묻지 않게 한다
     */
    public NoticeSettingResponse answerCompetitionNoticePrompt(CompetitionNoticePromptRequest request) {
        User user = authenticationFacade.getCurrentUser();
        UserNoticeSetting userNoticeSetting = user.getUserNoticeSetting();
        userNoticeSetting.answerCompetitionNoticePrompt(request.enabled(), LocalDateTime.now(clock));
        userNoticeSettingRepository.save(userNoticeSetting);
        return NoticeMapper.toNoticeSettingResponse(userNoticeSetting);
    }

    /**
     * 게시물 알림 설정 조회
     * 알림 설정은 Content 단위라 게시글/밸런스 게임 모두 같은 API 를 사용한다.
     */
    @Transactional(readOnly = true)
    public BoardNoticeSettingResponse getBoardNoticeSetting(Long id) {
        User user = authenticationFacade.getCurrentUser();
        Content content = contentRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        ContentNoticeSetting setting = findOrDefaultSetting(user.getId(), content.getId());

        return NoticeMapper.toBoardNoticeSettingResponse(id, setting);
    }

    /**
     * 게시물 알림 설정 토글 (댓글/좋아요/게시물 알림 전체 켜기/끄기)
     */
    public BoardNoticeSettingResponse toggleBoardNoticeSetting(Long id) {
        User user = authenticationFacade.getCurrentUser();
        Content content = contentRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        ContentNoticeSetting setting = findOrDefaultSetting(user.getId(), content.getId());

        setting.toggle();
        contentNoticeSettingRepository.save(setting);

        return NoticeMapper.toBoardNoticeSettingResponse(id, setting);
    }

    // 저장된 설정이 없으면 기본값(ON) 설정을 만들어 반환 (아직 저장하지 않음)
    private ContentNoticeSetting findOrDefaultSetting(Long userId, Long contentId) {
        return contentNoticeSettingRepository
                .findByUserIdAndContentId(userId, contentId)
                .orElseGet(() -> ContentNoticeSetting.builder()
                        .userId(userId)
                        .contentId(contentId)
                        .enabled(true)
                        .build());
    }

    /**
     * 게시물별 알림 활성화 여부 확인 (알림 발송 전 호출)
     */
    @Transactional(readOnly = true)
    public boolean isContentNoticeEnabled(Long userId, Long contentId) {
        return contentNoticeSettingRepository.findByUserIdAndContentId(userId, contentId)
                .map(ContentNoticeSetting::getEnabled)
                .orElse(true);
    }

    /**
     * 게시물 목록 > 알림을 끈 컨텐츠 ID 조회 (설정이 없으면 기본 활성화이므로 끈 것만 반환)
     */
    @Transactional(readOnly = true)
    public Set<Long> getNoticeDisabledContentIds(Long userId, List<Long> contentIds) {
        if (contentIds.isEmpty()) {
            return Set.of();
        }
        return contentNoticeSettingRepository.findByUserIdAndContentIdIn(userId, contentIds).stream()
                .filter(setting -> !setting.getEnabled())
                .map(ContentNoticeSetting::getContentId)
                .collect(Collectors.toSet());
    }

    // ── private helpers ──────────────────────────────────────────────────────

    /** 현재 유저의 숨기기 + 신고 게시글 contentId 합집합 */
    private Set<Long> getExcludedContentIds() {
        List<Long> hidden = boardHideService.getHiddenContentIds();
        List<Long> reported = reportService.getReportedTargetIds(ReportType.BOARD);
        return Stream.concat(hidden.stream(), reported.stream()).collect(Collectors.toSet());
    }

    /**
     * 좋아요 카드의 지금 좋아요 수 — 게시글 좋아요는 contentId, 댓글 좋아요는 commentId 로 한 번씩 센다 (N+1 없음)
     */
    private LikeCounts loadLikeCounts(List<Notice> notices) {
        List<Long> contentIds = notices.stream()
                .filter(n -> n.isLikeCard() && n.getPushType() == FcmPushType.CONTENTS_LIKE && n.getData() != null)
                .map(n -> Long.parseLong(n.getData()))
                .distinct()
                .toList();
        List<Long> commentIds = notices.stream()
                .filter(n -> n.isLikeCard() && n.getPushType() == FcmPushType.COMMENTS_LIKE && n.getRefId() != null)
                .map(Notice::getRefId)
                .distinct()
                .toList();
        Map<Long, Long> byContentId = contentIds.isEmpty() ? Map.of()
                : toCountMap(contentLikeRepository.countContentLikeByContentIds(contentIds));
        Map<Long, Long> byCommentId = commentIds.isEmpty() ? Map.of()
                : toCountMap(commentLikeRepository.countGroupByCommentIds(commentIds));
        return new LikeCounts(byContentId, byCommentId);
    }

    private static Map<Long, Long> toCountMap(List<Object[]> rows) {
        return rows.stream().collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    private record LikeCounts(Map<Long, Long> byContentId, Map<Long, Long> byCommentId) {
        long of(Notice n) {
            if (n.getPushType() == FcmPushType.COMMENTS_LIKE) {
                return n.getRefId() == null ? 0L : byCommentId.getOrDefault(n.getRefId(), 0L);
            }
            return n.getData() == null ? 0L : byContentId.getOrDefault(Long.parseLong(n.getData()), 0L);
        }

        /**
         * 알림함·안 읽은 수에서 뺄 좋아요 카드
         * - 좋아요가 전부 취소됨 (0개)
         * - 아직 푸시가 한 번도 안 감 (첫 기준 전 — 기준을 1보다 크게 바꾼 경우)
         * - 마지막 좋아요가 보관 기간(30일) 전 — 기준 사이 좋아요도 notifiedAt 을 올린다(#215). 카드는 이미 보낸 기준을 들고 있어 정리에서 지우지 않으므로 여기서 숨긴다
         */
        boolean isHidden(Notice n, LocalDateTime cutoff) {
            if (!n.isLikeCard()) return false;
            return of(n) == 0 || n.isLikeCardBeforeFirstPush() || n.getNotifiedAt().isBefore(cutoff);
        }
    }

    private LocalDateTime likeCardCutoff() {
        return LocalDateTime.now(clock).minusDays(NoticeCleanupService.RETENTION_DAYS);
    }

    // 대회 알림은 data 가 대회 id 다 (게시글·밸런스 게임은 contentId)
    private static boolean isCompetitionNotice(Notice n) {
        return n.getPushActionType() == PushActionType.COMPETITION_DETAIL;
    }

    /** 차단·숨기기·신고 기준으로 알림 노출 여부 판단 (게시글 기준이라 대회 알림은 대상 아님) */
    private boolean isVisible(Notice n, List<Long> blockedUserIds, Set<Long> excludedContentIds) {
        if (isCompetitionNotice(n)) {
            return true;
        }
        if (n.getSenderUserId() != null && blockedUserIds.contains(n.getSenderUserId())) {
            return false;
        }
        if (n.getData() != null && excludedContentIds.contains(Long.parseLong(n.getData()))) {
            return false;
        }
        return true;
    }

    /**
     * 알림 body 동적 계산
     * - 커뮤니티 알림 : NoticePreview.body (푸시 본문과 같은 규칙 — 게시글 제목 / 댓글 내용, 삭제·숨김 댓글은 null, #196)
     *                    + 내가 신고한 댓글은 null (푸시 때는 새 댓글이라 신고했을 수 없음)
     * - 대회 마감 · 밸런스 게임 결과 알림 : 발송 때 저장한 본문
     */
    private String computeBody(Notice notice,
                               Map<Long, String> boardTitleByContentId,
                               Map<Long, CommunityComments> commentByRefId,
                               Set<Long> reportedCommentIds) {
        return switch (notice.getPushType()) {
            // 대회 이름·마감 단계, 판의 선택지가 들어간 문구를 발송 때 저장해 둔다
            case COMPETITION_EARLY_BIRD_DEADLINE, COMPETITION_REGISTRATION_DEADLINE, BALANCE_RESULT -> notice.getBody();
            // 커뮤니티 알림: 푸시 본문과 같은 규칙 (NoticePreview.body), 값은 화면 단위 일괄 조회 결과에서
            default -> NoticePreview.body(notice.getPushType(),
                    notice.getData() == null ? null : Long.parseLong(notice.getData()),
                    notice.getRefId(),
                    boardTitleByContentId::get,
                    id -> reportedCommentIds.contains(id) ? null : commentByRefId.get(id));
        };
    }

    // 대회 알림 대상 상태: 대회가 없거나 미공개면 COMPETITION (앱은 상세로 보내지 않음)
    private String computeCompetitionDeletedStatus(Notice notice, Set<Long> publishedCompetitionIds) {
        if (notice.getData() == null) return null;
        return publishedCompetitionIds.contains(Long.parseLong(notice.getData())) ? null : "COMPETITION";
    }

    /**
     * 알림의 대상(게시글·댓글·대댓글) 삭제 상태 계산
     * - null     : 정상 (이동 가능)
     * - "BOARD"  : 게시글 삭제됨
     * - "COMMENT": 댓글 삭제됨 (게시글 존재)
     * - "REPLY"  : 대댓글 삭제됨 (게시글 존재)
     */
    private String computeDeletedStatus(Notice notice,
                                        Set<Long> existingContentIds,
                                        Map<Long, CommunityComments> commentByRefId) {
        if (notice.getData() == null) return null;

        Long contentId = Long.parseLong(notice.getData());
        if (!existingContentIds.contains(contentId)) {
            return "BOARD";
        }

        if (notice.getRefId() != null) {
            CommunityComments comment = commentByRefId.get(notice.getRefId());
            if (comment == null || comment.isDeleted()) {
                return switch (notice.getPushType()) {
                    case NEW_COMMENTS, COMMENTS_LIKE -> "COMMENT";
                    case NEW_CHILD_COMMENTS -> "REPLY";
                    default -> null;
                };
            }
        }
        return null;
    }
}
