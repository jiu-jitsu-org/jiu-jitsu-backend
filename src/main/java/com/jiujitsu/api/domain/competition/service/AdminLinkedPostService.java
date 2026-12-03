package com.jiujitsu.api.domain.competition.service;

import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.repository.BoardRepository;
import com.jiujitsu.api.domain.community.comment.service.CommunityCommentsService;
import com.jiujitsu.api.domain.community.content.repository.ContentLikeRepository;
import com.jiujitsu.api.domain.competition.dto.AdminLinkedPostResponse;
import com.jiujitsu.api.domain.competition.dto.LinkedPostReassignRequest;
import com.jiujitsu.api.domain.competition.entity.Competition;
import com.jiujitsu.api.domain.competition.repository.CompetitionRepository;
import com.jiujitsu.api.domain.notice.service.NoticeService;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import com.jiujitsu.api.global.fcm.entity.FcmPushType;
import com.jiujitsu.api.global.fcm.event.FcmPushEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminLinkedPostService {

    private final BoardRepository boardRepository;
    private final CompetitionRepository competitionRepository;
    private final CommunityCommentsService communityCommentsService;
    private final ContentLikeRepository contentLikeRepository;
    private final NoticeService noticeService;
    private final FcmPushEventPublisher fcmPushEventPublisher;

    public Page<AdminLinkedPostResponse> getLinkedPosts(Long competitionId, Pageable pageable) {
        if (!competitionRepository.existsById(competitionId)) {
            throw new ErrorException(ErrorCode.COMPETITION_NOT_FOUND);
        }

        Page<Board> boards = boardRepository.findByCompetitionId(competitionId, pageable);

        List<Long> contentIds = boards.map(b -> b.getContent().getId()).toList();
        Map<Long, Long> commentCounts = contentIds.isEmpty()
                ? Map.of()
                : communityCommentsService.getContentsComments(contentIds);
        Map<Long, Long> likeCounts = contentIds.isEmpty()
                ? Map.of()
                : toLikeCountMap(contentLikeRepository.countContentLikeByContentIds(contentIds));

        return boards.map(board -> toResponse(board, commentCounts, likeCounts));
    }

    @Transactional
    public void reassign(Long competitionId, Long boardId, LinkedPostReassignRequest request) {
        Board board = getLinkedBoard(competitionId, boardId);
        Competition target = competitionRepository.findById(request.targetCompetitionId())
                .orElseThrow(() -> new ErrorException(ErrorCode.COMPETITION_NOT_FOUND));

        board.changeCompetition(target);
        notifyAuthor(board, "운영자가 내 글의 연결 대회를 변경했어요.");
    }

    @Transactional
    public void unlink(Long competitionId, Long boardId) {
        Board board = getLinkedBoard(competitionId, boardId);
        board.changeCompetition(null);
        notifyAuthor(board, "운영자가 내 글의 대회 연결을 해제했어요.");
    }

    // ── private helpers ──────────────────────────────────────────────────────

    private Board getLinkedBoard(Long competitionId, Long boardId) {
        Board board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ErrorException(ErrorCode.BOARD_NOT_FOUND));
        if (!competitionId.equals(board.getCompetitionId())) {
            throw new ErrorException(ErrorCode.BOARD_NOT_LINKED_TO_COMPETITION);
        }
        return board;
    }

    private void notifyAuthor(Board board, String title) {
        User author = board.getCreatedBy();
        if (author == null) return;

        Map<String, String> data = Map.of(
                "type", "BOARD_DETAIL",
                "data", String.valueOf(board.getContent().getId())
        );
        noticeService.saveNotice(author.getId(), FcmPushType.LINKED_COMPETITION_CHANGED, data, null, board.getId());
        fcmPushEventPublisher.publish(author.getId(), FcmPushType.LINKED_COMPETITION_CHANGED, data, title, null);
    }

    private AdminLinkedPostResponse toResponse(Board board,
                                               Map<Long, Long> commentCounts,
                                               Map<Long, Long> likeCounts) {
        Long contentId = board.getContent().getId();
        User author = board.getCreatedBy();
        return new AdminLinkedPostResponse(
                board.getId(),
                board.getTitle(),
                author != null ? author.getId() : null,
                author != null ? author.getNickname() : null,
                board.getCreatedAt(),
                commentCounts.getOrDefault(contentId, 0L),
                likeCounts.getOrDefault(contentId, 0L),
                board.isHidden()
        );
    }

    private static Map<Long, Long> toLikeCountMap(List<Object[]> rows) {
        return rows.stream().collect(Collectors.toMap(
                r -> (Long) r[0],
                r -> (Long) r[1]
        ));
    }
}
