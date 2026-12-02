package com.jiujitsu.api.domain.community.board.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 게시글 검색 로그 (#통계)
 * 검색어와 결과 수를 기록한다. 누가 검색했는지는 남기지 않는다 (admin_notion.md 8.4).
 */
@Entity
@Table(
        name = "board_search_log",
        indexes = {
                @Index(name = "idx_board_search_log_at", columnList = "searched_at"),
                @Index(name = "idx_board_search_log_keyword_at", columnList = "keyword, searched_at")
        }
)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BoardSearchLog {

    public static final int KEYWORD_MAX_LENGTH = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 단어를 소문자 · 공백 하나로 이은 정규화된 검색어
    @Column(nullable = false, length = KEYWORD_MAX_LENGTH)
    private String keyword;

    @Column(name = "result_count", nullable = false)
    private long resultCount;

    @Column(name = "searched_at", nullable = false)
    private LocalDateTime searchedAt;
}
