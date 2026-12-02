package com.jiujitsu.api.domain.community.board.repository;

import com.jiujitsu.api.domain.community.board.entity.BoardCategoryViewLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface BoardCategoryViewLogRepository extends JpaRepository<BoardCategoryViewLog, Long> {

    // [categoryId, viewCount] 기간별 카테고리별 조회 수
    @Query("""
            SELECT l.categoryId, COUNT(l)
            FROM BoardCategoryViewLog l
            WHERE l.viewedAt >= :from AND l.viewedAt < :to
            GROUP BY l.categoryId
            ORDER BY COUNT(l) DESC
            """)
    List<Object[]> countByCategoryIdInPeriod(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
