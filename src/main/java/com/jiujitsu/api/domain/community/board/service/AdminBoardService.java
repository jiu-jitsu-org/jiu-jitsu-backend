package com.jiujitsu.api.domain.community.board.service;

import com.jiujitsu.api.domain.community.board.dto.AdminBoardDetailResponse;
import com.jiujitsu.api.domain.community.board.dto.AdminBoardListRequest;
import com.jiujitsu.api.domain.community.board.dto.AdminBoardListResponse;
import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardSpecifications;
import com.jiujitsu.api.domain.community.comment.service.CommunityCommentsService;
import com.jiujitsu.api.domain.community.report.entity.ReportType;
import com.jiujitsu.api.domain.community.report.repository.ReportCountProjection;
import com.jiujitsu.api.domain.community.report.repository.ReportRepository;
import com.jiujitsu.api.domain.file.ImageFile;
import com.jiujitsu.api.domain.file.dto.ImageInfo;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminBoardService {

    private final BoardRepository boardRepository;
    private final ReportRepository reportRepository;
    private final CommunityCommentsService communityCommentsService;

    public Page<AdminBoardListResponse> getList(AdminBoardListRequest request, Pageable pageable) {
        Specification<Board> spec = BoardSpecifications.withStatus(request.statusOrAll());

        if (request.categoryId() != null) {
            spec = spec.and(BoardSpecifications.inCategory(request.categoryId()));
        }
        if (request.keyword() != null && !request.keyword().isBlank()) {
            List<String> patterns = BoardService.toLikePatterns(BoardService.searchWords(request.keyword()));
            if (patterns.isEmpty()) {
                return Page.empty(pageable);
            }
            spec = spec.and(BoardSpecifications.containsAllWords(patterns));
        }

        Page<Board> page = boardRepository.findAll(spec, pageable);

        List<Long> contentIds = page.map(b -> b.getContent().getId()).toList();
        Map<Long, Long> reportCountMap = contentIds.isEmpty() ? Map.of() : toCountMap(
                reportRepository.countByReportTypeAndTargetIds(ReportType.BOARD, contentIds));
        Map<Long, Long> commentCountMap = contentIds.isEmpty() ? Map.of()
                : communityCommentsService.getContentsComments(contentIds);

        return page.map(board -> toListResponse(board, reportCountMap, commentCountMap));
    }

    public AdminBoardDetailResponse getDetail(Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));

        long reportCount = reportRepository.countByReportTypeAndTargetId(
                ReportType.BOARD, board.getContent().getId());
        long commentCount = communityCommentsService.getCountComments(board.getContent().getId());

        return toDetailResponse(board, reportCount, commentCount);
    }

    @Transactional
    public void hide(Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
        board.hide();
    }

    @Transactional
    public void unhide(Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
        board.unhide();
    }

    @Transactional
    public void delete(Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
        board.getContent().getImageFiles().forEach(ImageFile::deactivate);
        boardRepository.delete(board);
    }

    // ── private helpers ──────────────────────────────────────────────────────

    private AdminBoardListResponse toListResponse(Board board,
                                                  Map<Long, Long> reportCountMap,
                                                  Map<Long, Long> commentCountMap) {
        Long contentId = board.getContent().getId();
        User author = board.getCreatedBy();
        return new AdminBoardListResponse(
                board.getId(),
                contentId,
                board.getCategory().getId(),
                board.getCategory().getName(),
                board.getTitle(),
                truncate(board.getBody(), 100),
                author != null ? author.getId() : null,
                author != null ? author.getNickname() : null,
                reportCountMap.getOrDefault(contentId, 0L),
                commentCountMap.getOrDefault(contentId, 0L),
                board.getContent().getViewCount(),
                board.isHidden(),
                board.getCreatedAt()
        );
    }

    private AdminBoardDetailResponse toDetailResponse(Board board, long reportCount, long commentCount) {
        User author = board.getCreatedBy();
        List<ImageInfo> images = board.getContent().getImageFiles().stream()
                .map(ImageInfo::from).collect(Collectors.toList());
        List<String> tags = board.getTags().stream()
                .map(t -> t.getName()).collect(Collectors.toList());
        return new AdminBoardDetailResponse(
                board.getId(),
                board.getContent().getId(),
                board.getCategory().getId(),
                board.getCategory().getName(),
                board.getTitle(),
                board.getBody(),
                author != null ? author.getId() : null,
                author != null ? author.getNickname() : null,
                reportCount,
                commentCount,
                board.getContent().getViewCount(),
                board.isHidden(),
                images,
                tags,
                board.getCompetitionId(),
                board.getCreatedAt(),
                board.getUpdatedAt()
        );
    }

    private static String truncate(String text, int maxLength) {
        if (text == null) return "";
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "...";
    }

    private static Map<Long, Long> toCountMap(List<ReportCountProjection> projections) {
        return projections.stream()
                .collect(Collectors.toMap(ReportCountProjection::getTargetId, ReportCountProjection::getCount));
    }
}
