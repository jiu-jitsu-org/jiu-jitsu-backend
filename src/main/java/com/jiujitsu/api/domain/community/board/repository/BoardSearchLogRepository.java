package com.jiujitsu.api.domain.community.board.repository;

import com.jiujitsu.api.domain.community.board.entity.BoardSearchLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface BoardSearchLogRepository extends JpaRepository<BoardSearchLog, Long> {

    // 기간 내 총 검색 횟수
    long countBySearchedAtBetween(LocalDateTime from, LocalDateTime to);

    // [keyword, count, lastSearchedAt] 많이 검색된 순
    @Query("""
            SELECT l.keyword, COUNT(l), MAX(l.searchedAt)
            FROM BoardSearchLog l
            WHERE l.searchedAt >= :from AND l.searchedAt < :to
            GROUP BY l.keyword
            ORDER BY COUNT(l) DESC, MAX(l.searchedAt) DESC
            """)
    List<Object[]> findTopKeywords(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to,
                                   org.springframework.data.domain.Pageable pageable);
}
