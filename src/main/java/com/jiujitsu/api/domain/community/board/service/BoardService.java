package com.jiujitsu.api.domain.community.board.service;

import com.jiujitsu.api.domain.community.board.dto.*;
import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.entity.BoardCategory;
import com.jiujitsu.api.domain.community.board.entity.BoardListType;
import com.jiujitsu.api.domain.community.board.factory.BoardFactory;
import com.jiujitsu.api.domain.file.ImageFile;
import com.jiujitsu.api.domain.community.board.mapper.BoardMapper;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardSpecifications;
import com.jiujitsu.api.domain.community.comment.service.CommunityCommentsService;
import com.jiujitsu.api.domain.community.content.dto.ContentViewResponse;
import com.jiujitsu.api.domain.community.content.entity.Content;
import com.jiujitsu.api.domain.community.content.service.ContentService;
import com.jiujitsu.api.domain.community.profile.entity.CommunityProfile;
import com.jiujitsu.api.domain.community.profile.service.CommunityProfileService;
import com.jiujitsu.api.domain.community.report.entity.ReportType;
import com.jiujitsu.api.domain.community.report.service.ReportService;
import com.jiujitsu.api.domain.competition.dto.CompetitionListItem;
import com.jiujitsu.api.domain.competition.entity.Competition;
import com.jiujitsu.api.domain.competition.service.CompetitionQueryService;
import com.jiujitsu.api.domain.notice.service.NoticeService;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.service.AuthenticationFacade;
import com.jiujitsu.api.domain.user.service.SuspensionGuard;
import com.jiujitsu.api.domain.user.service.UserBlockService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.profanity.ProfanityFilter;
import com.jiujitsu.api.global.util.LikeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
@Transactional
public class BoardService {

    private final AuthenticationFacade authenticationFacade;
    private final UserRepository userRepository;
    private final BoardRepository boardRepository;
    private final BoardFactory boardFactory;
    private final BoardMapper boardMapper;
    private final BoardCategoryService boardCategoryService;
    private final CommunityCommentsService communityCommentsService;
    private final ContentService contentService;
    private final UserBlockService userBlockService;
    private final NoticeService noticeService;
    private final ReportService reportService;
    private final BoardHideService boardHideService;
    private final CommunityProfileService communityProfileService;
    private final CompetitionQueryService competitionQueryService;
    private final ProfanityFilter profanityFilter;
    private final com.jiujitsu.api.domain.community.board.repository.BoardIdempotencyKeyRepository boardIdempotencyKeyRepository;
    private final SuspensionGuard suspensionGuard;

    private static final int COMPETITION_STORY_LIMIT = 5;
    private static final int SEARCH_WORD_LIMIT = 10;
    private static final Pattern SEARCH_WORD_SEPARATOR = Pattern.compile("[\\s\\u00A0\\u3000]+");

    /**
     * 게시물 목록 조회
     */
    @Transactional(readOnly = true)
    public Page<BoardListResponse> getList(BoardListRequest boardListRequest, Pageable pageable) {
        BoardListType boardListType = boardListRequest.boardListType();
        FeedExclusions excluded = getFeedExclusions();

        // 대회 조건은 공개 대회만 (대회 이야기와 같은 기준) (#269)
        Long competitionId = boardListRequest.competitionId();
        if (competitionId != null) {
            competitionQueryService.getPublished(competitionId);
        }

        Specification<Board> condition = BoardSpecifications.visibleInFeed(excluded.authorIds(), excluded.contentIds());
        switch (boardListType) {
            case CATEGORY -> {
                if (boardListRequest.categoryId() == null) {
                    return Page.empty(pageable);
                }
                condition = condition.and(BoardSpecifications.inCategory(boardListRequest.categoryId()));
            }
            case SEARCH -> {
                List<String> words = searchWords(boardListRequest.searchKeyword());
                if (words.isEmpty()) {
                    return Page.empty(pageable);
                }
                condition = condition.and(BoardSpecifications.containsAllWords(toLikePatterns(words)));
            }
            default -> {
            }
        }
        if (competitionId != null) {
            condition = condition.and(BoardSpecifications.inCompetition(competitionId));
        }
        // 커서 페이징: cursorId(contentId) 가 있으면 그 글 다음부터 조회 (page=0 고정)
        if (boardListRequest.cursorId() != null) {
            Board cursorBoard = boardRepository.findByContent_Id(boardListRequest.cursorId())
                    .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
            condition = condition.and(BoardSpecifications.beforeCursor(cursorBoard.getCreatedAt(), cursorBoard.getId()));
            pageable = PageRequest.of(0, pageable.getPageSize(), pageable.getSort());
        }
        Page<Board> page = boardRepository.findAll(condition, pageable);

        return mapBoardsToResponse(page);
    }

    /**
     * 게시글 조회수 올리기 ('봤음', #249) — 상세를 열 때 한 번. 작성자는 첫 1회만, 그 밖에는 부를 때마다 +1
     * 상세 조회와 같은 기준으로 볼 수 없는 글(없음 · 숨김 · 내가 신고)은 BOARD_NOT_FOUND
     */
    public ContentViewResponse increaseView(Long contentId) {
        Optional<User> currentUser = authenticationFacade.getCurrentUserOptional();
        Board board = findViewableBoard(contentId, currentUser);

        // getCreatedBy() == null: 작성자 영구 삭제 → 누구도 작성자가 아님 (#240)
        boolean isAuthor = board.getCreatedBy() != null
                && Objects.equals(board.getCreatedBy(), currentUser.orElse(null));
        return contentService.increaseViewCount(contentId, isAuthor);
    }

    // 상세 · 조회수가 같은 기준으로 여는 글 — 없거나 전체 숨김이거나 내가 신고한 글은 BOARD_NOT_FOUND
    private Board findViewableBoard(Long contentId, Optional<User> currentUser) {
        Board board = boardRepository.findByContent_Id(contentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));

        // 전체 숨김 처리된 게시물
        if (board.isHidden()) {
            throw new ErrorException(ErrorCode.BOARD_NOT_FOUND);
        }

        // 신고한 게시물은 신고자에게 숨김
        currentUser.ifPresent(user -> {
            if (reportService.hasReported(user, ReportType.BOARD, contentId)) {
                throw new ErrorException(ErrorCode.BOARD_NOT_FOUND);
            }
        });
        return board;
    }

    /**
     * 대회 이야기 (대회 상세, 비로그인 가능) — 이 대회를 고른 최신 글 최대 5개와 전체 글 수 (#270)
     * 피드와 같은 글이 빠진다 (숨김·차단 작성자·내가 신고·내가 숨김). 카테고리와 상관없이 세므로 FEED + competitionId 목록과 같은 범위.
     * 없거나 미공개 대회면 COMPETITION_NOT_FOUND
     */
    @Transactional(readOnly = true)
    public CompetitionStoriesResponse getCompetitionStories(Long competitionId) {
        competitionQueryService.getPublished(competitionId);
        FeedExclusions excluded = getFeedExclusions();

        Page<Board> latest = boardRepository.findAll(
                BoardSpecifications.visibleInFeed(excluded.authorIds(), excluded.contentIds())
                        .and(BoardSpecifications.inCompetition(competitionId)),
                PageRequest.of(0, COMPETITION_STORY_LIMIT, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));

        return new CompetitionStoriesResponse(latest.getTotalElements(), mapBoardsToResponses(latest.getContent()));
    }

    /**
     * 게시물 상세 조회
     * 조회수는 여기서 올리지 않는다 (#249) — 웹이 화면을 맞추려고 같은 방문 안에서 여러 번 부르고, 링크 미리보기 수집기도 읽는다.
     * 조회수는 상세를 열 때 한 번 부르는 increaseView(POST /board/{id}/views)
     */
    public BoardResponse getById(Long contentId) {
        Optional<User> currentUser = authenticationFacade.getCurrentUserOptional();
        Board board = findViewableBoard(contentId, currentUser);
        // getCreatedBy() == null: 작성자 영구 삭제 → 누구도 작성자가 아님 (#240)
        boolean isAuthor = board.getCreatedBy() != null
                && Objects.equals(board.getCreatedBy(), currentUser.orElse(null));

        // 댓글 수 조회
        long commentCount = communityCommentsService.getCountComments(contentId);

        // 좋아요 수 조회
        long likeCount = contentService.getContentLikeCount(List.of(contentId))
                .getOrDefault(contentId, 0L);

        // 저장 수 조회
        long saveCount = contentService.getContentSaveCount(List.of(contentId))
                .getOrDefault(contentId, 0L);

        // 설정 여부 확인
        Set<Long> commentedContentIds = new HashSet<>();
        Set<Long> likedContentIds = new HashSet<>();
        Set<Long> savedContentIds = new HashSet<>();

        Boolean noticeEnabled = null;
        boolean isHidden = false;
        if (currentUser.isPresent()) {
            commentedContentIds = communityCommentsService.getUserCommentedContentIds(currentUser.get().getId(), List.of(contentId));
            likedContentIds = contentService.getUserLikedContentIds(currentUser.get().getId(), List.of(contentId));
            savedContentIds = contentService.getUserSavedContentIds(currentUser.get().getId(), List.of(contentId));
            noticeEnabled = noticeService.isContentNoticeEnabled(currentUser.get().getId(), contentId);
            isHidden = boardHideService.isHiddenByCurrentUser(contentId);
            // 글을 열었으면 그 글에 대한 내 알림은 읽음 (#246)
            noticeService.readContentNotices(currentUser.get().getId(), contentId);
        }

        // 작성자 프로필 조회
        CommunityProfile authorProfile = getAuthorProfile(board);

        // 연결된 대회 카드
        CompetitionListItem competition = getCompetitionCard(board);

        // dto 생성
        return boardMapper.toResponse(
                board,
                authorProfile,
                commentCount,
                likeCount,
                saveCount,
                commentedContentIds.contains(contentId),
                likedContentIds.contains(contentId),
                savedContentIds.contains(contentId),
                noticeEnabled,
                isAuthor,
                isHidden,
                competition
                );
    }

    /**
     * 게시물 작성
     * - idempotencyKey 가 있으면 같은 키로 이미 만들어진 글을 반환 (중복 등록 방지, #321)
     */
    public BoardResponse create(BoardCreateRequest request, String idempotencyKey) {
        // 로그인 유저 조회 (중복 방지 키 확인에 user.getId() 필요)
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);

        // 중복 방지 키 확인: 같은 키로 이미 등록된 글이 있으면 그 글을 반환
        if (idempotencyKey != null) {
            Optional<com.jiujitsu.api.domain.community.board.entity.BoardIdempotencyKey> existing =
                    boardIdempotencyKeyRepository.findByKeyAndUserId(idempotencyKey, user.getId());
            if (existing.isPresent()) {
                Board existingBoard = boardRepository.findByContent_Id(existing.get().getContentId())
                        .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
                return boardMapper.toResponse(existingBoard, user,
                        communityProfileService.findProfile(user).orElse(null),
                        getCompetitionCard(existingBoard));
            }
        }

        // 금칙어 검사 (제목·본문·태그)
        profanityFilter.validate(request.title(), request.bodyOrEmpty());
        profanityFilter.validateTags(request.tagsOrEmpty());

        // 등록 카테고리 조회
        BoardCategory category = boardCategoryService.findActiveCategory(request.categoryId());

        // 연결 대회 조회 (선택, 공개 대회만)
        Competition competition = request.competitionId() == null ? null : competitionQueryService.getPublished(request.competitionId());

        // content 생성
        Content content = boardFactory.createContent(request.imageFileIdListOrEmpty());

        // Board 생성
        Board board = boardFactory.createBoard(category, content, competition, request.title(), request.bodyOrEmpty(), request.tagsOrEmpty());
        board = boardRepository.save(board);

        // 중복 방지 키 저장 (있을 때만)
        if (idempotencyKey != null) {
            boardIdempotencyKeyRepository.save(
                    com.jiujitsu.api.domain.community.board.entity.BoardIdempotencyKey.builder()
                            .key(idempotencyKey)
                            .userId(user.getId())
                            .contentId(board.getContent().getId())
                            .createdAt(java.time.LocalDateTime.now())
                            .build());
        }

        // dto 생성
        return boardMapper.toResponse(board, user, communityProfileService.findProfile(user).orElse(null), getCompetitionCard(board));
    }

    /**
     * 게시물 수정
     */
    public BoardResponse update(Long contentId, BoardUpdateRequest request) {
        // 게시물 조회
        Board board = boardRepository.findByContent_Id(contentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));

        // 권한 체크
        User user = authenticationFacade.getCurrentUser();
        suspensionGuard.checkWriteAllowed(user);
        board.validateOwner(user);

        // 금칙어 검사 (제목·본문·태그)
        profanityFilter.validate(request.getTitle(), request.getBody());
        profanityFilter.validateTags(request.getTags());

        if (request.getCategoryId() != null) {
            board.changeCategory(boardCategoryService.findActiveCategory(request.getCategoryId()));
        }
        if (request.getTitle() != null && !request.getTitle().isBlank()) {
            board.changeTitle(request.getTitle());
        }
        // 내용은 선택이라 빈 값 · 공백만은 내용을 지운다 (null 은 그대로) (#264)
        if (request.getBody() != null) {
            board.changeBody(request.getBody().isBlank() ? "" : request.getBody());
        }

        // 기존 이미지 모두 제거 후 재생성
        Content content = board.getContent();
        List<ImageFile> oldImages = new ArrayList<>(content.getImageFiles());
        content.getImageFiles().clear();
        List<ImageFile> newImages = boardFactory.createImageFiles(request.getImageFileIdList());
        content.addImageFiles(newImages);

        // 목록에서 빠진 이미지를 TEMP로 복귀 → TTL 배치가 수거
        Set<Long> newImageIds = newImages.stream().map(ImageFile::getId).collect(Collectors.toSet());
        oldImages.stream()
                .filter(img -> !newImageIds.contains(img.getId()))
                .forEach(ImageFile::deactivate);

        if (request.getTags() != null) {
            boardFactory.replaceTags(board, request.getTags());
        }

        // 대회 연결은 보낸 값으로 교체 (null = 해제). 지금 연결과 같으면 그대로 — 연결 뒤 미공개로 바뀐 대회도 유지
        if (!Objects.equals(request.getCompetitionId(), board.getCompetitionId())) {
            board.changeCompetition(request.getCompetitionId() == null
                    ? null : competitionQueryService.getPublished(request.getCompetitionId()));
        }

        // 이미지·태그만 바꾼 경우 Board 엔티티가 dirty 상태가 되지 않아
        // @LastModifiedDate 가 갱신되지 않으므로, 항상 touch() 로 dirty 상태를 보장한다.
        board.touch();

        // 수정여부 업데이트를 위한 flush 강제호출
        boardRepository.flush();

        // dto 생성
        return boardMapper.toResponse(board, board.getCreatedBy(), getAuthorProfile(board), getCompetitionCard(board));
    }

    /**
     * 게시물 삭제
     */
    public void delete(Long contentId) {
        Board board = boardRepository.findByContent_Id(contentId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));

        // 권한 체크
        board.validateOwner(authenticationFacade.getCurrentUser());

        // 연결된 이미지를 TEMP로 복귀 → TTL 배치가 수거
        board.getContent().getImageFiles().forEach(ImageFile::deactivate);

        boardRepository.delete(board);
    }

    /**
     * 내가 작성한 게시물 조회
     */
    @Transactional(readOnly = true)
    public Page<BoardListResponse> getWriteList(Pageable pageable) {
        User user = authenticationFacade.getCurrentUser();
        Page<Board> page = boardRepository.findAllByCreatedByAndNotHidden(user, pageable);

        return mapBoardsToResponse(page);
    }

    /**
     * 특정 사용자가 쓴 글 목록 (비로그인 가능)
     * - 차단 관계이면 404
     * - 신고/숨김 콘텐츠 제외 (뷰어 기준)
     */
    @Transactional(readOnly = true)
    public Page<BoardListResponse> getUserBoardList(Long userId, Pageable pageable) {
        userRepository.findById(userId)
                .filter(u -> u.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> new ErrorException(ErrorCode.USER_NOT_FOUND));

        authenticationFacade.getCurrentUserOptional().ifPresent(viewer -> {
            if (userBlockService.isBlockedBetween(viewer.getId(), userId)) {
                throw new ErrorException(ErrorCode.USER_NOT_FOUND);
            }
        });

        List<Long> reportedContentIds = reportService.getReportedTargetIds(ReportType.BOARD);
        List<Long> hiddenContentIds = boardHideService.getHiddenContentIds();
        List<Long> excludedContentIds = Stream.concat(reportedContentIds.stream(), hiddenContentIds.stream())
                .distinct().toList();
        List<Long> excludedContentIdsSentinel = excludedContentIds.isEmpty() ? List.of(-1L) : excludedContentIds;

        Page<Board> page = boardRepository.findAllByUserFiltered(userId, excludedContentIdsSentinel, pageable);
        return mapBoardsToResponse(page);
    }

    /**
     * 내가 저장한 게시물 조회
     */
    @Transactional(readOnly = true)
    public Page<BoardListResponse> getSaveList(Pageable pageable) {
        User user = authenticationFacade.getCurrentUser();
        Page<Board> page = boardRepository.findSavedBoardsNotHidden(user.getId(), pageable);

        return mapBoardsToResponse(page);
    }

    private Page<BoardListResponse> mapBoardsToResponse(Page<Board> boardPage) {
        return new PageImpl<>(mapBoardsToResponses(boardPage.getContent()), boardPage.getPageable(), boardPage.getTotalElements());
    }

    private List<BoardListResponse> mapBoardsToResponses(List<Board> boards) {
        // 컨텐츠(공통) 조회
        List<Long> contentIds = boards.stream()
                .map(b -> b.getContent().getId())
                .toList();

        // 댓글 조회
        Map<Long, Long> commentCountMap = contentIds.isEmpty()
                ? Map.of()
                : communityCommentsService.getContentsComments(contentIds);

        // 좋아요 조회
        Map<Long, Long> contentLikeMap = contentIds.isEmpty()
                ? Map.of()
                : contentService.getContentLikeCount(contentIds);

        // 저장 조회
        Map<Long, Long> contentSaveMap = contentIds.isEmpty()
                ? Map.of()
                : contentService.getContentSaveCount(contentIds);

        // 설정 여부 확인
        Set<Long> commentedContentIds = new HashSet<>();
        Set<Long> likedContentIds = new HashSet<>();
        Set<Long> savedContentIds = new HashSet<>();

        // 좋아요/댓글/저장 여부
        Optional<User> user = authenticationFacade.getCurrentUserOptional();
        if (user.isPresent()) {
            commentedContentIds = communityCommentsService.getUserCommentedContentIds(user.get().getId(), contentIds);
            likedContentIds = contentService.getUserLikedContentIds(user.get().getId(), contentIds);
            savedContentIds = contentService.getUserSavedContentIds(user.get().getId(), contentIds);
        }

        // 작성자 프로필 일괄 조회
        Map<Long, CommunityProfile> authorProfileMap = communityProfileService.getProfilesByUserIds(
                boards.stream()
                        .map(Board::getCreatedBy)
                        .filter(Objects::nonNull)
                        .map(User::getId)
                        .collect(Collectors.toSet())
        );

        // 연결된 대회 카드 일괄 조회 (미공개 대회는 카드 없음)
        Map<Long, CompetitionListItem> competitionCards = competitionQueryService.getCards(
                boards.stream()
                        .map(Board::getCompetitionId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet())
        );

        Set<Long> finalCommentedContentIds = commentedContentIds;
        Set<Long> finalLikedContentIds = likedContentIds;
        Set<Long> finalSavedContentIds = savedContentIds;
        return boards.stream().map(board -> {
                    Long contentId = board.getContent().getId();

                    return boardMapper.toBoardListResponse(
                            board,
                            board.getCreatedBy() == null ? null : authorProfileMap.get(board.getCreatedBy().getId()),
                            commentCountMap.getOrDefault(contentId, 0L),
                            contentLikeMap.getOrDefault(contentId, 0L),
                            contentSaveMap.getOrDefault(contentId, 0L),
                            finalCommentedContentIds.contains(contentId),
                            finalLikedContentIds.contains(contentId),
                            finalSavedContentIds.contains(contentId),
                            board.getCreatedBy() != null && Objects.equals(board.getCreatedBy(), user.orElse(null)),
                            board.getCompetitionId() == null ? null : competitionCards.get(board.getCompetitionId())
                    );
                }
        ).toList();
    }

    // 연결된 대회 카드 (연결 없거나 미공개면 null)
    private CompetitionListItem getCompetitionCard(Board board) {
        Long competitionId = board.getCompetitionId();
        return competitionId == null ? null : competitionQueryService.getCards(List.of(competitionId)).get(competitionId);
    }

    /**
     * 검색어 → 검색 단어: 공백(NBSP · 전각 포함)으로 나누고 소문자로, 같은 단어는 하나로, 최대 SEARCH_WORD_LIMIT 개 (#265).
     * 비었거나 공백만이면 빈 목록 → 검색 결과 빈 페이지
     */
    public static List<String> searchWords(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        return Arrays.stream(SEARCH_WORD_SEPARATOR.split(keyword.strip().toLowerCase(Locale.ROOT)))
                .filter(word -> !word.isEmpty())
                .distinct()
                .limit(SEARCH_WORD_LIMIT)
                .toList();
    }

    // 검색 단어 → LIKE 패턴 (%단어%, 이스케이프 후)
    public static List<String> toLikePatterns(List<String> words) {
        return words.stream().map(word -> "%" + LikeUtil.escape(word) + "%").toList();
    }

    /**
     * 피드에서 빼는 글: 내가 차단한 작성자, 내가 신고한 글, 내가 숨긴 글 (비로그인은 없음)
     * 빈 리스트일 때 IN 절 오류 방지용 sentinel(-1)
     */
    private FeedExclusions getFeedExclusions() {
        List<Long> blockedUserIds = userBlockService.getBlockedUserIds();
        List<Long> reportedContentIds = reportService.getReportedTargetIds(ReportType.BOARD);
        List<Long> hiddenContentIds = boardHideService.getHiddenContentIds();

        List<Long> excludedAuthorIds = blockedUserIds.isEmpty() ? List.of(-1L) : blockedUserIds;
        List<Long> mergedExcludedContentIds = Stream.concat(reportedContentIds.stream(), hiddenContentIds.stream())
                .distinct().toList();
        List<Long> excludedContentIds = mergedExcludedContentIds.isEmpty() ? List.of(-1L) : mergedExcludedContentIds;
        return new FeedExclusions(excludedAuthorIds, excludedContentIds);
    }

    private record FeedExclusions(List<Long> authorIds, List<Long> contentIds) {
    }

    // 작성자 커뮤니티 프로필 (미작성 시 null)
    private CommunityProfile getAuthorProfile(Board board) {
        return communityProfileService.findProfile(board.getCreatedBy()).orElse(null);
    }
}
