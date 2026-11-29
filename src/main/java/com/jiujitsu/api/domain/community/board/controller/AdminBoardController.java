package com.jiujitsu.api.domain.community.board.controller;

import com.jiujitsu.api.domain.community.board.dto.AdminBoardDetailResponse;
import com.jiujitsu.api.domain.community.board.dto.AdminBoardListRequest;
import com.jiujitsu.api.domain.community.board.dto.AdminBoardListResponse;
import com.jiujitsu.api.domain.community.board.service.AdminBoardService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.annotation.ApiErrorCodeExamples;
import com.jiujitsu.api.global.exception.annotation.CommonApiResponses;
import com.jiujitsu.api.global.security.annotation.AdminOnly;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

@Tag(name = "admin-board-controller", description = "관리자 커뮤니티 게시물 관리 API")
@CommonApiResponses
@AdminOnly
@RestController
@RequestMapping("/admin/boards")
@RequiredArgsConstructor
public class AdminBoardController {

    private final AdminBoardService adminBoardService;

    @Operation(summary = "게시물 목록", description = "검색어·카테고리·상태(ALL/NORMAL/HIDDEN)로 필터링. 기본 최신순.")
    @GetMapping
    public Page<AdminBoardListResponse> getList(
            @Parameter(description = "검색어 (제목·본문·태그 AND 검색)") @RequestParam(required = false) String keyword,
            @Parameter(description = "카테고리 ID") @RequestParam(required = false) Long categoryId,
            @Parameter(description = "상태 필터 (ALL·NORMAL·HIDDEN, 기본 ALL)") @RequestParam(required = false) com.jiujitsu.api.domain.community.board.dto.AdminBoardStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return adminBoardService.getList(new AdminBoardListRequest(keyword, categoryId, status), pageable);
    }

    @Operation(summary = "게시물 상세", description = "boardId 기준 상세 조회 (숨김 게시물 포함).")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @GetMapping("/{boardId}")
    public AdminBoardDetailResponse getDetail(
            @Parameter(description = "게시글 ID") @PathVariable Long boardId
    ) {
        return adminBoardService.getDetail(boardId);
    }

    @Operation(summary = "게시물 숨김 처리", description = "게시물을 숨김 처리합니다. 이미 숨김 상태여도 오류 없이 처리됩니다.")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @PatchMapping("/{boardId}/hide")
    public void hide(
            @Parameter(description = "게시글 ID") @PathVariable Long boardId
    ) {
        adminBoardService.hide(boardId);
    }

    @Operation(summary = "게시물 숨김 해제", description = "숨김 처리된 게시물을 다시 노출합니다.")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @PatchMapping("/{boardId}/unhide")
    public void unhide(
            @Parameter(description = "게시글 ID") @PathVariable Long boardId
    ) {
        adminBoardService.unhide(boardId);
    }

    @Operation(summary = "게시물 삭제", description = "게시물을 삭제합니다. 연결 이미지도 함께 비활성화됩니다.")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @DeleteMapping("/{boardId}")
    public void delete(
            @Parameter(description = "게시글 ID") @PathVariable Long boardId
    ) {
        adminBoardService.delete(boardId);
    }
}
