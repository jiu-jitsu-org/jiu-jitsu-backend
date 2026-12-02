package com.jiujitsu.api.domain.community.board.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 카테고리 탭 조회 로그 (#통계)
 * 누가 조회했는지는 남기지 않는다 (admin_notion.md 8.4).
 */
@Entity
@Table(
        name = "board_category_view_log",
        indexes = {
                @Index(name = "idx_board_category_view_log_at", columnList = "viewed_at"),
                @Index(name = "idx_board_category_view_log_cat_at", columnList = "category_id, viewed_at")
        }
)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BoardCategoryViewLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(name = "viewed_at", nullable = false)
    private LocalDateTime viewedAt;
}
