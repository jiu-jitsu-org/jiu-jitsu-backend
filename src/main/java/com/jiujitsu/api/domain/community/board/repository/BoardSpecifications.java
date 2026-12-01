package com.jiujitsu.api.domain.community.board.repository;

import com.jiujitsu.api.domain.community.board.entity.Board;
import com.jiujitsu.api.domain.community.board.entity.BoardTag;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;

/**
 * 게시글 목록 조건. 검색 단어 수만큼 조건이 늘어 @Query 하나로 쓸 수 없으므로 Specification 으로 둔다
 * (Criteria API — 네이티브 SQL 없음, H2·PostgreSQL 같은 동작)
 */
public final class BoardSpecifications {

    private static final char LIKE_ESCAPE = '\\';

    private BoardSpecifications() {
    }

    // 피드와 같은 제외 조건: 숨김 글, 차단한 작성자, 내가 신고 · 숨긴 글 (IN 절이라 빈 목록 대신 sentinel 을 받는다)
    public static Specification<Board> visibleInFeed(List<Long> excludedAuthorIds, List<Long> excludedContentIds) {
        return (root, query, cb) -> cb.and(
                cb.isNull(root.get("hiddenAt")),
                cb.not(root.get("createdBy").get("id").in(excludedAuthorIds)),
                cb.not(root.get("content").get("id").in(excludedContentIds)));
    }

    public static Specification<Board> inCategory(Long categoryId) {
        return (root, query, cb) -> cb.equal(root.get("category").get("id"), categoryId);
    }

    // 이 대회를 고른 글 (대회 상세 → 홈 피드 '이 대회 글만') (#269)
    public static Specification<Board> inCompetition(Long competitionId) {
        return (root, query, cb) -> cb.equal(root.get("competition").get("id"), competitionId);
    }

    /**
     * 검색: 단어마다 제목 · 본문 · 태그 중 한 곳에 들어 있는 글 (모든 단어 AND).
     * 글 쪽은 띄어쓰기 · 줄바꿈을 지우고 소문자로 비교하므로, 패턴은 같은 형태(공백 없음 · 소문자)에 LIKE 이스케이프(\)가 끝난 값
     */
    public static Specification<Board> containsAllWords(List<String> patterns) {
        return (root, query, cb) -> cb.and(patterns.stream()
                .map(pattern -> containsWord(root, query, cb, pattern))
                .toArray(Predicate[]::new));
    }

    private static Predicate containsWord(Root<Board> root, CriteriaQuery<?> query, CriteriaBuilder cb, String pattern) {
        Subquery<Long> tag = query.subquery(Long.class);
        Root<BoardTag> tagRoot = tag.from(BoardTag.class);
        tag.select(tagRoot.get("id")).where(
                cb.equal(tagRoot.get("board"), root),
                cb.like(normalized(cb, tagRoot.get("name")), pattern, LIKE_ESCAPE));

        return cb.or(
                cb.like(normalized(cb, root.get("title")), pattern, LIKE_ESCAPE),
                cb.like(normalized(cb, root.get("body")), pattern, LIKE_ESCAPE),
                cb.exists(tag));
    }

    // 붙여 넣은 글에 섞이는 공백 (일반 · 줄바꿈 · 탭 · NBSP · 전각)
    private static final List<String> BLANKS = List.of(" ", "\n", "\r", "\t", "\u00A0", "\u3000");

    // 공백을 지우고 소문자로 ('오픈 매트' = '오픈매트', 'NoGi' = 'nogi')
    private static Expression<String> normalized(CriteriaBuilder cb, Expression<String> text) {
        Expression<String> result = text;
        for (String blank : BLANKS) {
            result = cb.function("replace", String.class, result, cb.literal(blank), cb.literal(""));
        }
        return cb.lower(result);
    }

    /**
     * 커서 페이징: 주어진 기준 시각보다 이전에 등록된 글, 또는 같은 시각이면 boardId 가 더 작은 글
     * (createdAt DESC, id DESC 정렬 기준)
     */
    public static Specification<Board> beforeCursor(java.time.LocalDateTime cursorCreatedAt, Long cursorBoardId) {
        return (root, query, cb) -> cb.or(
                cb.lessThan(root.get("createdAt"), cursorCreatedAt),
                cb.and(
                        cb.equal(root.get("createdAt"), cursorCreatedAt),
                        cb.lessThan(root.get("id"), cursorBoardId)
                )
        );
    }

    // ── 어드민 전용 ──────────────────────────────────────────────────────────

    /** 상태 필터 (ALL: 조건 없음, NORMAL: hiddenAt IS NULL, HIDDEN: hiddenAt IS NOT NULL) */
    public static Specification<Board> withStatus(com.jiujitsu.api.domain.community.board.dto.AdminBoardStatus status) {
        return (root, query, cb) -> switch (status) {
            case NORMAL -> cb.isNull(root.get("hiddenAt"));
            case HIDDEN -> cb.isNotNull(root.get("hiddenAt"));
            default -> cb.conjunction();
        };
    }
}
