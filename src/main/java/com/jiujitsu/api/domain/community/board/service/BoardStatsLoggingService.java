package com.jiujitsu.api.domain.community.board.service;

import com.jiujitsu.api.domain.community.board.entity.BoardCategoryViewLog;
import com.jiujitsu.api.domain.community.board.entity.BoardListType;
import com.jiujitsu.api.domain.community.board.entity.BoardSearchLog;
import com.jiujitsu.api.domain.community.board.dto.BoardListRequest;
import com.jiujitsu.api.domain.community.board.repository.BoardCategoryViewLogRepository;
import com.jiujitsu.api.domain.community.board.repository.BoardSearchLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 카테고리 탭 조회·검색 통계 로그 기록 (#통계)
 * 첫 페이지 요청만 센다 (다음 페이지 요청으로 중복 집계하지 않기 위해).
 * 실패해도 목록 조회 응답은 막지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BoardStatsLoggingService {

    private final BoardCategoryViewLogRepository categoryViewLogRepository;
    private final BoardSearchLogRepository searchLogRepository;

    public void record(BoardListRequest request, Pageable pageable, long totalElements) {
        if (pageable.getPageNumber() != 0) return;

        try {
            if (request.boardListType() == BoardListType.CATEGORY && request.categoryId() != null) {
                categoryViewLogRepository.save(BoardCategoryViewLog.builder()
                        .categoryId(request.categoryId())
                        .viewedAt(LocalDateTime.now())
                        .build());
            } else if (request.boardListType() == BoardListType.SEARCH) {
                List<String> words = BoardService.searchWords(request.searchKeyword());
                if (!words.isEmpty() && totalElements > 0) {
                    // 결과 있는 검색만 (0건은 BoardSearchMissService 가 담당)
                    String keyword = String.join(" ", words);
                    if (keyword.length() > BoardSearchLog.KEYWORD_MAX_LENGTH) {
                        keyword = keyword.substring(0, BoardSearchLog.KEYWORD_MAX_LENGTH);
                    }
                    searchLogRepository.save(BoardSearchLog.builder()
                            .keyword(keyword)
                            .resultCount(totalElements)
                            .searchedAt(LocalDateTime.now())
                            .build());
                }
            }
        } catch (RuntimeException e) {
            log.warn("통계 로그 기록 실패", e);
        }
    }
}
