package com.jiujitsu.api.domain.community.comment.service;

import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.comment.dto.BoardSummaryInGroup;
import com.jiujitsu.api.domain.community.comment.dto.CommentSummaryInGroup;
import com.jiujitsu.api.domain.community.comment.dto.CommentThreadResponse;
import com.jiujitsu.api.domain.community.comment.dto.CommentsListRequest;
import com.jiujitsu.api.domain.community.comment.dto.CommentsSortType;
import com.jiujitsu.api.domain.community.comment.dto.CommunityCommentsResponse;
import com.jiujitsu.api.domain.community.comment.dto.CommunityCommentsWriteRequest;
import com.jiujitsu.api.domain.community.comment.dto.UserCommentGroupResponse;
import com.jiujitsu.api.domain.community.comment.dto.like.CommentLikeRequest;
import com.jiujitsu.api.domain.community.comment.dto.like.CommentLikeResponse;
import com.jiujitsu.api.domain.community.comment.entity.CommentLike;
import com.jiujitsu.api.domain.community.comment.entity.CommunityComments;
import com.jiujitsu.api.domain.community.comment.event.CommentNoticeEvent;
import com.jiujitsu.api.domain.community.comment.factory.CommentFactory;
import com.jiujitsu.api.domain.community.comment.factory.CommentLikeFactory;
import com.jiujitsu.api.domain.community.comment.mapper.CommentLikeMapper;
import com.jiujitsu.api.domain.community.comment.mapper.CommentMapper;
import com.jiujitsu.api.domain.community.comment.repository.CommentLikeRepository;
import com.jiujitsu.api.domain.community.comment.repository.CommunityCommentsRepository;
import com.jiujitsu.api.domain.community.content.entity.Content;
import com.jiujitsu.api.domain.community.content.repository.ContentRepository;
import com.jiujitsu.api.domain.community.profile.entity.CommunityProfile;
import com.jiujitsu.api.domain.community.profile.service.CommunityProfileService;
import com.jiujitsu.api.domain.community.report.entity.ReportType;
import com.jiujitsu.api.domain.community.report.service.ReportService;
import com.jiujitsu.api.domain.notice.event.LikeNoticeEvent;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.AuthenticationFacade;
import com.jiujitsu.api.domain.user.service.SuspensionGuard;
import com.jiujitsu.api.domain.user.service.UserBlockService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.fcm.entity.FcmPushType;
import com.jiujitsu.api.global.fcm.entity.PushActionType;
import com.jiujitsu.api.global.profanity.ProfanityFilter;
import com.jiujitsu.api.global.util.AuthenticationUtil;
import com.jiujitsu.api.global.util.ConstraintViolationUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CommunityCommentsService {

    private final TransactionTemplate transactionTemplate;
    private final CommentLikeRepository commentLikeRepository;
    private final CommunityCommentsRepository communityCommentsRepository;
    private final ContentRepository contentRepository;
    private final BoardRepository boardRepository;
    private final UserRepository userRepository;
    private final AuthenticationFacade authenticationFacade;
    private final UserBlockService userBlockService;
    private final ReportService reportService;
    private final ApplicationEventPublisher eventPublisher;
    private final CommentFactory commentFactory;
    private final CommentMapper commentMapper;
    private final CommentLikeFactory commentLikeFactory;
    private final CommentLikeMapper commentLikeMapper;
    private final CommunityProfileService communityProfileService;
    private final ProfanityFilter profanityFilter;
    private final SuspensionGuard suspensionGuard;


    private static final int INITIAL_CHILD_LIMIT = 3;
    private static final int COMMENT_PAGE_SIZE = 20;
    private static final int REPLY_PAGE_SIZE = 10;

    /**
     * 댓글 목록 조회 (페이징)
     * 최상위 댓글을 20개씩 페이징하며, 대댓글은 sortType 기준 3개만 미리보기로 포함한다.
     * 나머지 대댓글은 대댓글 추가 조회로 가져온다.
     */
    @Transactional(readOnly = true)
    public Slice<CommunityCommentsResponse> getComments(CommentsListRequest request, Pageable pageable) {
        Long contentId = request.id();
        CommentsSortType sortType = request.sortType();

        contentRepository.findById(contentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        Set<Long> blockedUserIds = new HashSet<>(userBlockService.getBlockedUserIds());
        Set<Long> reportedCommentIdSet = new HashSet<>(reportService.getReportedTargetIds(ReportType.COMMENT));

        Sort sort = toSort(sortType);
        int pageSize = pageable.getPageSize();
        Pageable pageRequest = new OffsetLimitRequest(pageable.getOffset(), pageSize + 1, sort);

        List<CommunityComments> fetched = communityCommentsRepository.findRootCommentsByContentIdFiltered(contentId, pageRequest);
        boolean hasNext = fetched.size() > pageSize;
        List<CommunityComments> roots = hasNext ? fetched.subList(0, pageSize) : fetched;

        List<Long> rootIds = roots.stream().map(CommunityComments::getId).toList();
        List<CommunityComments> replies = rootIds.isEmpty()
                ? List.of()
                : communityCommentsRepository.findRepliesByParentIds(rootIds);

        Map<Long, List<CommunityComments>> childrenByParentId = replies.stream()
                .collect(Collectors.groupingBy(CommunityComments::getParentId, LinkedHashMap::new, Collectors.toList()));

        List<CommunityComments> all = new ArrayList<>(roots);
        all.addAll(replies);
        CommentViewContext viewContext = buildViewContext(all, blockedUserIds, reportedCommentIdSet);

        List<CommunityCommentsResponse> result = roots.stream()
                .map(root -> {
                    List<CommunityComments> children = sortComments(
                            childrenByParentId.getOrDefault(root.getId(), List.of()),
                            sortType
                    );
                    List<CommunityCommentsResponse> preview = children.stream()
                            .limit(INITIAL_CHILD_LIMIT)
                            .map(child -> toResponse(child, new ArrayList<>(), 0L, viewContext))
                            .toList();
                    return toResponse(root, new ArrayList<>(preview), (long) children.size(), viewContext);
                })
                .toList();

        return new SliceImpl<>(result, PageRequest.of(pageable.getPageNumber(), pageSize, sort), hasNext);
    }

    /**
     * 대댓글 추가 조회
     * 댓글 목록의 미리보기 3개 이후부터 10개씩 페이징한다. 정렬은 댓글 목록과 동일한 sortType을 따른다.
     */
    @Transactional(readOnly = true)
    public Slice<CommunityCommentsResponse> getReplies(Long commentId, int page, CommentsSortType sortType) {
        if (page < 0) {
            throw new ErrorException(ErrorCode.WRONG_PARAMETER);
        }

        communityCommentsRepository.findById(commentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));

        Set<Long> blockedUserIds = new HashSet<>(userBlockService.getBlockedUserIds());
        Set<Long> reportedCommentIdSet = new HashSet<>(reportService.getReportedTargetIds(ReportType.COMMENT));

        Sort sort = toSort(sortType);
        long offset = INITIAL_CHILD_LIMIT + (long) page * REPLY_PAGE_SIZE;
        Pageable pageable = new OffsetLimitRequest(offset, REPLY_PAGE_SIZE + 1, sort);

        List<CommunityComments> fetched = communityCommentsRepository.findRepliesByParentId(commentId, pageable);
        boolean hasNext = fetched.size() > REPLY_PAGE_SIZE;
        List<CommunityComments> pageItems = hasNext ? fetched.subList(0, REPLY_PAGE_SIZE) : fetched;

        CommentViewContext viewContext = buildViewContext(pageItems, blockedUserIds, reportedCommentIdSet);
        List<CommunityCommentsResponse> content = pageItems.stream()
                .map(reply -> toResponse(reply, new ArrayList<>(), 0L, viewContext))
                .toList();

        return new SliceImpl<>(content, PageRequest.of(page, REPLY_PAGE_SIZE, sort), hasNext);
    }

    /**
     * 댓글 하나 (알림에서 연 댓글, #271). 대댓글이면 원 댓글과 함께
     * - 원 댓글은 댓글 목록 항목과 같은 모양 (sortType 기준 대댓글 미리보기 3개 · 대댓글 수)
     * - 보이는 기준은 목록과 같음: 관리자 숨김은 목록에 없으므로 COMMENT_NOT_FOUND, 삭제 · 신고 · 차단은 목록처럼 표시 · 마스킹
     */
    @Transactional(readOnly = true)
    public CommentThreadResponse getCommentThread(Long commentId, CommentsSortType sortType) {
        CommunityComments target = findListedComment(commentId);
        boolean isReply = target.getParentId() != null && target.getParentId() != 0;
        CommunityComments root = isReply ? findListedComment(target.getParentId()) : target;

        Set<Long> blockedUserIds = new HashSet<>(userBlockService.getBlockedUserIds());
        Set<Long> reportedCommentIdSet = new HashSet<>(reportService.getReportedTargetIds(ReportType.COMMENT));

        List<CommunityComments> children = sortComments(
                communityCommentsRepository.findRepliesByParentIds(List.of(root.getId())), sortType);
        List<CommunityComments> all = new ArrayList<>(children);
        all.add(root);
        CommentViewContext viewContext = buildViewContext(all, blockedUserIds, reportedCommentIdSet);

        List<CommunityCommentsResponse> preview = children.stream()
                .limit(INITIAL_CHILD_LIMIT)
                .map(child -> toResponse(child, new ArrayList<>(), 0L, viewContext))
                .toList();
        CommunityCommentsResponse rootResponse = toResponse(root, new ArrayList<>(preview), (long) children.size(), viewContext);
        CommunityCommentsResponse replyResponse = isReply ? toResponse(target, new ArrayList<>(), 0L, viewContext) : null;

        return new CommentThreadResponse(root.getContent().getId(), rootResponse, replyResponse);
    }

    // 댓글 목록에 나오는 댓글만 (findRootCommentsByContentIdFiltered 와 같은 기준: 숨김이 아니거나, 삭제 · 신고 표시로 남는 댓글)
    private CommunityComments findListedComment(Long commentId) {
        CommunityComments comment = communityCommentsRepository.findById(commentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));
        boolean listed = comment.getHiddenAt() == null
                || comment.getDeletedAt() != null
                || Boolean.TRUE.equals(comment.getIsReported());
        if (!listed) {
            throw new ErrorException(ErrorCode.COMMENT_NOT_FOUND);
        }
        return comment;
    }

    /**
     * 댓글 작성
     */
    public CommunityCommentsResponse createComment(CommunityCommentsWriteRequest request) {
        // 금칙어 검사
        profanityFilter.validate(request.body());

        // 로그인 확인
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);

        // 컨텐츠 조회
        Content content = contentRepository.findById(request.contentId())
                .orElseThrow(() -> new ErrorException(ErrorCode.CONTENT_NOT_FOUND));

        // 대댓글일 경우 부모댓글 조회
        Long parentID = request.parentId() == null ? 0L : request.parentId();
        Optional<CommunityComments> parentComments = communityCommentsRepository.findById(parentID);

        // 대댓글의 답글 버튼으로 쓴 답글이면 그 대댓글 (#216). 지워졌거나 숨겨졌거나 내 대댓글이면 태그 없는 답글로
        Optional<CommunityComments> mentioned = findMentionedReply(request.normalizedMentionCommentId(), parentID, parentComments.isPresent(), user.getId());

        // 댓글 entity 생성
        CommunityComments communityComments = commentFactory.createComments(content, parentID, request.body(),
                mentioned.map(CommunityComments::getId).orElse(null));
        communityCommentsRepository.save(communityComments);

        // 알림 설정 (커밋 후 FCM 발송 + 알림 저장)
        User boardWriter = content.getCreatedBy();

        // 딥링크 목적지는 푸시 종류가 아니라 대상 컨텐츠 타입이 결정한다 (게시글 / 밸런스 게임)
        PushActionType actionType = content.getContentType().getPushActionType();

        // 알림2 받는 사람 - 태그한 대댓글 작성자, 태그가 없으면 부모(최상위) 댓글 작성자. 본인(내 댓글에 단 답글)에게는 없음
        // (받는 사람 기준 탈퇴·받는 사람이 쓴 사람을 차단·글 숨김·신고·알림 설정은 CommentNoticeEventListener 가 거른다)
        Long replyRecipientId = mentioned.or(() -> parentComments)
                .map(CommunityComments::getCreatedBy)
                .map(User::getId)
                .filter(recipientId -> !Objects.equals(user.getId(), recipientId))
                .orElse(null);

        // 알림1 - 게시글에 댓글 달렸을 때 게시글 작성자에게
        // 글쓴이 알림을 받는 컨텐츠만 (밸런스 게임 제외, ContentType#notifiesWriter)
        // 단, 게시글 작성자가 이번 답글의 알림2를 받으면 그것으로 대체한다 (중복 방지).
        // 태그 답글이면 알림2가 태그된 사람에게 가므로, 게시글 작성자가 최상위 댓글 작성자여도 알림1을 받는다 (#216)
        boolean notifyBoardWriter = content.getContentType().isNotifiesWriter();
        // 게시글 작성자가 탈퇴 정리로 지워졌으면(null) 보낼 사람이 없다
        if (notifyBoardWriter && boardWriter != null && !Objects.equals(user.getId(), boardWriter.getId())
                && !Objects.equals(boardWriter.getId(), replyRecipientId)) {
            eventPublisher.publishEvent(new CommentNoticeEvent(
                    boardWriter.getId(),
                    content.getId(),
                    FcmPushType.NEW_COMMENTS,
                    Map.of("type", actionType.name(),
                           "data", content.getId().toString(),
                           "commentId", communityComments.getId().toString()),
                    user.getId(),
                    communityComments.getId()
            ));
        }

        // 알림2 - 댓글에 대댓글 달렸을 때 (태그 답글이면 태그된 대댓글 작성자에게)
        if (replyRecipientId != null) {
            eventPublisher.publishEvent(new CommentNoticeEvent(
                    replyRecipientId,
                    content.getId(),
                    FcmPushType.NEW_CHILD_COMMENTS,
                    Map.of("type", actionType.name(),
                           "data", content.getId().toString(),
                           "commentId", communityComments.getId().toString()),
                    user.getId(),
                    communityComments.getId()
            ));
        }

        // 작성자 프로필 조회
        CommunityProfile authorProfile = communityProfileService.findProfile(user).orElse(null);

        return commentMapper.toCommunityCommentsResponse(communityComments, user, authorProfile, new ArrayList<>());
    }

    /**
     * 답글 버튼을 누른 대댓글 (#216). 태그가 없으면 비어 있다
     * - 대댓글 작성이 아닌데 태그하거나, 없는 댓글·다른 스레드의 댓글이면 WRONG_PARAMETER
     * - 최상위 댓글 자신, 그사이 지워졌거나 숨겨진(신고 포함) 대댓글, 작성자가 탈퇴한 대댓글, 내 대댓글이면 비어 있다
     *   = 태그 없는 답글 (최상위 댓글 작성자에게 알림)
     */
    private Optional<CommunityComments> findMentionedReply(Long mentionCommentId, Long parentId, boolean isReply, Long writerId) {
        if (mentionCommentId == null) {
            return Optional.empty();
        }
        if (!isReply) {
            throw new ErrorException(ErrorCode.WRONG_PARAMETER);
        }
        if (mentionCommentId.equals(parentId)) {
            return Optional.empty();
        }
        CommunityComments mentioned = communityCommentsRepository.findById(mentionCommentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.WRONG_PARAMETER));
        if (!mentioned.isReplyIn(parentId)) {
            throw new ErrorException(ErrorCode.WRONG_PARAMETER);
        }
        User author = mentioned.getCreatedBy();   // 탈퇴 정리(UserCleanupService)로 회원 행이 지워졌으면 null
        boolean gone = author == null || author.getStatus() == UserStatus.DELETED;
        if (mentioned.isDeleted() || mentioned.isHidden() || gone || Objects.equals(author.getId(), writerId)) {
            return Optional.empty();
        }
        return Optional.of(mentioned);
    }

    /**
     * 댓글 좋아요 등록/취소 (토글)
     * 같은 사람의 요청이 동시에 들어와 둘 다 "좋아요 없음"으로 보고 저장하면, 늦은 쪽은 유니크 제약
     * ({@link CommentLike#UNIQUE_CONSTRAINT})에 걸린다. 에러가 난 트랜잭션은 다시 쓸 수 없으므로(PostgreSQL)
     * 롤백하고 새 트랜잭션에서 지금 상태로 응답한다. 알림은 커밋된 요청만 나간다. (#199)
     * 같은 클래스 안에서 트랜잭션을 나눠야 해서 TransactionTemplate 으로 실행한다
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CommentLikeResponse createCommentLike(CommentLikeRequest request) {
        try {
            return transactionTemplate.execute(status -> toggleCommentLike(request));
        } catch (DataIntegrityViolationException e) {
            // 이 트랜잭션이 쓰는 유니크는 (댓글, 사람)뿐이다 (PK 는 IDENTITY 라 충돌하지 않는다는 전제) → 유니크 위반이면 동시 요청.
            // 그 밖의 위반(FK 등)은 그대로 드러낸다. 전제가 깨진 경우(PK 시퀀스 어긋남 등)를 추적할 수 있게 원인을 남긴다
            if (!ConstraintViolationUtil.isUniqueViolation(e)) {
                throw e;
            }
            log.info("댓글 좋아요 동시 요청 충돌 → 지금 상태로 응답 commentId={} cause={}",
                    request.commentId(), e.getMostSpecificCause().getMessage());
            return transactionTemplate.execute(status -> currentCommentLike(request));
        }
    }

    private CommentLikeResponse toggleCommentLike(CommentLikeRequest request) {
        // 로그인 유저 정보 조회
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);

        // 댓글 조회
        CommunityComments comment = communityCommentsRepository.findById(request.commentId())
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));

        // 기존 좋아요 조회
        CommentLike newLike = null;
        if (commentLikeRepository.existsByCommentIdAndCreatedById(comment.getId(), user.getId())) {
            // 좋아요 취소 (제약 전 중복 저장된 행이 있으면 함께 지운다)
            commentLikeRepository.deleteAllByCommentIdAndCreatedById(comment.getId(), user.getId());
        } else {
            // 좋아요 등록
            newLike = commentLikeFactory.createCommentLike(comment);
            commentLikeRepository.save(newLike);

            // getCreatedBy() == null: 작성자가 영구 삭제된 경우 — 알림만 건너뜀 (#240)
            if (comment.getCreatedBy() != null
                    && !Objects.equals(user.getId(), comment.getCreatedBy().getId())) {
                Content content = comment.getContent();
                // data 는 상세 화면을 여는 데 쓰이므로 commentId 가 아닌 contentId 를 보낸다. 댓글은 commentId 로 따로 (#271)
                // 나머지 3개 푸시와 동일한 규약이며, 밸런스 상세(GET /community/balance-game/{contentId})
                // 진입에도 contentId 가 필요하다. (#136)
                // 알림은 커밋 뒤 댓글별 개수 기준으로 처리한다 (#196, LikeNoticeService)
                eventPublisher.publishEvent(new LikeNoticeEvent(
                        comment.getCreatedBy().getId(),
                        content.getId(),
                        comment.getId(),
                        FcmPushType.COMMENTS_LIKE,
                        Map.of("type", content.getContentType().getPushActionType().name(),
                               "data", content.getId().toString(),
                               "commentId", comment.getId().toString())
                ));
            }
        }

        return commentLikeMapper.toCommentLikeResponse(comment, newLike != null, countCommentLike(comment.getId()));
    }

    // 동시 요청이 먼저 좋아요를 저장해 유니크 제약에 걸린 경우 → 지금 상태로 응답 (#199)
    // 보통은 좋아요 상태지만, 그 사이 같은 사람의 다음 요청이 취소했으면 취소 상태다
    private CommentLikeResponse currentCommentLike(CommentLikeRequest request) {
        User user = authenticationFacade.getCurrentUser();
        CommunityComments comment = communityCommentsRepository.findById(request.commentId())
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));

        boolean liked = commentLikeRepository.existsByCommentIdAndCreatedById(comment.getId(), user.getId());
        return commentLikeMapper.toCommentLikeResponse(comment, liked, countCommentLike(comment.getId()));
    }

    private long countCommentLike(Long commentId) {
        return commentLikeRepository.countGroupByCommentIds(List.of(commentId))
                .stream()
                .findFirst()
                .map(row -> ((Number) row[1]).longValue())
                .orElse(0L);
    }

    /**
     * 댓글 삭제
     * 대댓글이 있으면 soft-delete (deletedAt 설정), 없으면 hard-delete
     */
    public void deleteComment(Long commentId) {
        CommunityComments comment = communityCommentsRepository.findById(commentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));

        // 수정 권한 체크
        comment.validateOwner(authenticationFacade.getCurrentUser());

        comment.softDelete();
    }

    /**
     * 댓글 삭제 되돌리기
     * - 이미 복구된 댓글(deletedAt == null)이면 성공으로 처리 (더블탭 방어)
     * - 삭제 후 {@value RESTORE_LIMIT_SECONDS}초 초과 시 COMMENT_RESTORE_EXPIRED 반환 (프론트 분기용)
     * - 알림 재발송 없음
     */
    private static final int RESTORE_LIMIT_SECONDS = 30;

    public void restoreComment(Long commentId) {
        CommunityComments comment = communityCommentsRepository.findById(commentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.COMMENT_NOT_FOUND));

        comment.validateOwner(authenticationFacade.getCurrentUser());

        // 이미 복구된 상태 → idempotent 성공
        if (comment.getDeletedAt() == null) {
            return;
        }

        // 복구 가능 시간 초과
        if (comment.getDeletedAt().plusSeconds(RESTORE_LIMIT_SECONDS).isBefore(LocalDateTime.now())) {
            throw new ErrorException(ErrorCode.COMMENT_RESTORE_EXPIRED);
        }

        comment.restore();
    }

    /**
     * 특정 사용자가 쓴 댓글 목록 — 원글 단위로 묶어서 반환 (비로그인 가능)
     * - 차단 관계이면 404
     * - 삭제된 댓글, 숨김 게시물 제외
     * - 대댓글 포함
     * - 묶음 정렬: 해당 원글에서 가장 최근에 댓글 단 시각 기준 최신순
     * - 묶음 내 댓글 정렬: 최신순
     */
    @Transactional(readOnly = true)
    public Page<UserCommentGroupResponse> getUserCommentGroups(Long userId, Pageable pageable) {
        userRepository.findById(userId)
                .filter(u -> u.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> new ErrorException(ErrorCode.USER_NOT_FOUND));

        // 차단 확인 & 소유자 여부
        User viewer = authenticationFacade.getCurrentUserOptional().orElse(null);
        if (viewer != null && userBlockService.isBlockedBetween(viewer.getId(), userId)) {
            throw new ErrorException(ErrorCode.USER_NOT_FOUND);
        }
        boolean isOwner = viewer != null && viewer.getId().equals(userId);

        // 뷰어가 차단한 사용자의 게시물 제외
        List<Long> blockedIds = userBlockService.getBlockedUserIds();
        List<Long> excludedAuthorIds = blockedIds.isEmpty() ? List.of(-1L) : blockedIds;

        // 타인이 볼 때: 뷰어가 직접 신고한 댓글 ID 목록 (본인은 해당 없음)
        List<Long> reportedCommentIds = List.of(-1L);
        if (!isOwner) {
            List<Long> raw = reportService.getReportedTargetIds(ReportType.COMMENT);
            if (!raw.isEmpty()) reportedCommentIds = raw;
        }

        // Step 1: 묶음 페이징 — boardId + latestCommentedAt
        Pageable step1Pageable = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        Page<Object[]> groupPage = isOwner
                ? communityCommentsRepository.findBoardsWithLatestCommentByUser(userId, excludedAuthorIds, step1Pageable)
                : communityCommentsRepository.findBoardsWithLatestCommentByUserFiltered(userId, excludedAuthorIds, reportedCommentIds, step1Pageable);

        List<Long> boardIds = groupPage.getContent().stream()
                .map(row -> (Long) row[0])
                .toList();

        if (boardIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, groupPage.getTotalElements());
        }

        // Step 2: Board 조회 및 contentId 매핑
        Map<Long, Board> boardById = boardRepository.findAllById(boardIds).stream()
                .collect(Collectors.toMap(Board::getId, b -> b));

        Map<Long, Long> contentIdByBoardId = boardById.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getContent().getId()));

        // Step 3: 해당 contentId들에 달린 user 댓글 일괄 조회
        List<Long> contentIds = new ArrayList<>(contentIdByBoardId.values());
        List<CommunityComments> rawComments = isOwner
                ? communityCommentsRepository.findByContentIdsAndUserId(contentIds, userId)
                : communityCommentsRepository.findByContentIdsAndUserIdFiltered(contentIds, userId, reportedCommentIds);
        Map<Long, List<CommunityComments>> commentsByContentId = rawComments
                .stream()
                .collect(Collectors.groupingBy(c -> c.getContent().getId()));

        // Step 4: 묶음 조립 (Step 1의 순서 유지)
        List<UserCommentGroupResponse> groups = groupPage.getContent().stream()
                .filter(row -> boardById.containsKey((Long) row[0]))
                .map(row -> {
                    Long boardId = (Long) row[0];
                    java.time.LocalDateTime latestAt = (java.time.LocalDateTime) row[1];
                    Board board = boardById.get(boardId);
                    Long contentId = contentIdByBoardId.get(boardId);
                    List<CommentSummaryInGroup> comments = commentsByContentId
                            .getOrDefault(contentId, List.of())
                            .stream()
                            .map(CommentSummaryInGroup::from)
                            .toList();
                    return new UserCommentGroupResponse(BoardSummaryInGroup.from(board), latestAt, comments);
                })
                .toList();

        return new PageImpl<>(groups, pageable, groupPage.getTotalElements());
    }

    /**
     * 게시글 단건 > 댓글 카운트 조회
     */
    @Transactional(readOnly = true)
    public long getCountComments(Long contentId) {
        return communityCommentsRepository
                .countVisibleRootComments(contentId);
    }

    /**
     * 게시글 목록 > 댓글 카운트 조회
     */
    @Transactional(readOnly = true)
    public Map<Long, Long> getContentsComments(List<Long> contentIds) {
        return communityCommentsRepository.countTopLevelCommentsByContentIds(contentIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> ((Number) row[1]).longValue()));
    }

    /**
     * 게시글 - 댓글id 조회
     */
    @Transactional(readOnly = true)
    public Set<Long> getUserCommentedContentIds(Long userId, List<Long> contentIds) {
        return communityCommentsRepository.findUserCommentedContentIds(userId, contentIds);
    }

    private boolean isRootComment(CommunityComments comment) {
        return comment.getParentId() == null || Objects.equals(comment.getParentId(), 0L);
    }

    private boolean isCreateDesc(CommentsSortType sortType) {
        return Objects.equals(sortType, CommentsSortType.CREATE_DESC);
    }

    private Sort toSort(CommentsSortType sortType) {
        Sort.Direction direction = isCreateDesc(sortType) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return Sort.by(direction, "createdAt").and(Sort.by(direction, "id"));
    }

    private List<CommunityComments> sortComments(List<CommunityComments> comments, CommentsSortType sortType) {
        Comparator<CommunityComments> comparator = Comparator
                .comparing(CommunityComments::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(CommunityComments::getId);
        if (isCreateDesc(sortType)) {
            comparator = comparator.reversed();
        }
        return comments.stream().sorted(comparator).toList();
    }

    private CommentViewContext buildViewContext(List<CommunityComments> comments,
                                                Set<Long> blockedUserIds,
                                                Set<Long> reportedCommentIdSet) {
        List<Long> commentIds = comments.stream().map(CommunityComments::getId).toList();

        Map<Long, Long> likeCountMap = commentIds.isEmpty()
                ? Map.of()
                : commentLikeRepository.countGroupByCommentIds(commentIds).stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> ((Number) row[1]).longValue()
                ));

        Set<Long> likedCommentIds = commentIds.isEmpty()
                ? Set.of()
                : AuthenticationUtil.getCurrentUserId()
                .map(userId -> new HashSet<>(commentLikeRepository.findLikedCommentIds(commentIds, userId)))
                .orElseGet(HashSet::new);

        User user = authenticationFacade.getCurrentUserOptional().orElse(null);
        Set<Long> repliedParentIds = (user == null || commentIds.isEmpty())
                ? Set.of()
                : communityCommentsRepository.findRepliedParentIds(user.getId(), commentIds);

        // 작성자 프로필 일괄 조회
        Map<Long, CommunityProfile> authorProfileMap = communityProfileService.getProfilesByUserIds(
                comments.stream()
                        .map(CommunityComments::getCreatedBy)
                        .filter(Objects::nonNull)
                        .map(User::getId)
                        .collect(Collectors.toSet())
        );

        return new CommentViewContext(likeCountMap, likedCommentIds, user, blockedUserIds, reportedCommentIdSet, repliedParentIds, authorProfileMap);
    }

    private CommunityCommentsResponse toResponse(CommunityComments comment,
                                                 List<CommunityCommentsResponse> childrenList,
                                                 Long childCount,
                                                 CommentViewContext viewContext) {
        return commentMapper.toCommunityCommentsResponse(
                comment,
                comment.getCreatedBy() == null ? null : viewContext.authorProfileMap().get(comment.getCreatedBy().getId()),
                childrenList,
                viewContext.likeCountMap().getOrDefault(comment.getId(), 0L),
                viewContext.likedCommentIds().contains(comment.getId()),
                Objects.equals(comment.getCreatedBy(), viewContext.user()),
                viewContext.reportedCommentIdSet().contains(comment.getId()),
                comment.getCreatedBy() != null && viewContext.blockedUserIds().contains(comment.getCreatedBy().getId()),
                viewContext.repliedParentIds().contains(comment.getId()),
                childCount
        );
    }

    private record CommentViewContext(
            Map<Long, Long> likeCountMap,
            Set<Long> likedCommentIds,
            User user,
            Set<Long> blockedUserIds,
            Set<Long> reportedCommentIdSet,
            Set<Long> repliedParentIds,
            Map<Long, CommunityProfile> authorProfileMap
    ) {
    }

    private record OffsetLimitRequest(long offset, int size, Sort sort) implements Pageable {
        @Override
        public int getPageNumber() {
            return 0;
        }

        @Override
        public int getPageSize() {
            return size;
        }

        @Override
        public long getOffset() {
            return offset;
        }

        @Override
        public Sort getSort() {
            return sort;
        }

        @Override
        public Pageable next() {
            return new OffsetLimitRequest(offset + size, size, sort);
        }

        @Override
        public Pageable previousOrFirst() {
            return this;
        }

        @Override
        public Pageable first() {
            return this;
        }

        @Override
        public Pageable withPage(int pageNumber) {
            return this;
        }

        @Override
        public boolean hasPrevious() {
            return false;
        }
    }
}
