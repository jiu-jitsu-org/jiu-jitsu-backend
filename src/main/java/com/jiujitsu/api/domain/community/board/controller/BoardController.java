package com.jiujitsu.api.domain.community.board.controller;

import com.jiujitsu.api.domain.community.board.dto.*;
import com.jiujitsu.api.domain.community.board.service.BoardCategoryService;
import com.jiujitsu.api.domain.community.board.service.BoardHideService;
import com.jiujitsu.api.domain.community.board.service.BoardSearchMissService;
import com.jiujitsu.api.domain.community.board.service.BoardService;
import com.jiujitsu.api.domain.community.board.service.BoardStatsLoggingService;
import com.jiujitsu.api.domain.community.content.dto.ContentLikeResponse;
import com.jiujitsu.api.domain.community.content.dto.ContentViewResponse;
import com.jiujitsu.api.domain.community.content.dto.ContentSaveResponse;
import com.jiujitsu.api.domain.community.content.service.ContentService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.annotation.ApiErrorCodeExamples;
import com.jiujitsu.api.global.exception.annotation.CommonApiResponses;
import com.jiujitsu.api.global.exception.annotation.LoginErrorExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "board-controller", description = "커뮤니티 게시글 API")
@CommonApiResponses
@RestController
@RequestMapping("/board")
@RequiredArgsConstructor
public class BoardController {

    private final BoardService boardService;
    private final BoardCategoryService boardCategoryService;
    private final BoardHideService boardHideService;
    private final BoardSearchMissService boardSearchMissService;
    private final BoardStatsLoggingService boardStatsLoggingService;
    private final ContentService contentService;

    /**
     * 카테고리
     */
    @Operation(summary = "카테고리 목록 조회", description = "사용 중인 카테고리를 보이는 순서대로, 설명 한 줄과 함께 반환합니다.")
    @GetMapping("/category")
    public List<BoardCategoryResponse> getCategory() {
        return boardCategoryService.getCategory();
    }


    /**
     * 게시물
     */
    @Operation(summary = "게시글 목록 조회", description = "피드(FEED) · 카테고리(CATEGORY) · 검색(SEARCH) 페이징 게시글 목록을 최신순으로 조회합니다. boardListType 은 필수 (없으면 400 R0001). 숨김 · 차단한 작성자 · 내가 신고 · 숨긴 글은 빠집니다.\n\n"
            + "검색(SEARCH)\n"
            + "- searchKeyword 를 띄어쓰기로 나눠 모든 단어가 제목 · 본문 · 태그 중 어딘가에 든 글 (단어마다 다른 곳이어도 됨)\n"
            + "- 글 쪽 띄어쓰기 · 줄바꿈과 영문 대소문자는 무시 ('오픈 매트' = '오픈매트', 'nogi' = 'NoGi'), % _ 는 글자 그대로\n"
            + "- 같은 단어는 하나로, 단어는 10개까지. 모든 카테고리에서 찾음 (categoryId 무시)\n"
            + "- searchKeyword 가 없거나 빈 값 · 공백만이면 빈 페이지\n\n"
            + "대회 조건(competitionId, 선택)\n"
            + "- 주면 그 대회를 고른 글만. 목록 종류와 같이 씀\n"
            + "- 대회 이야기 · 이야기 수는 카테고리와 상관없이 이 대회를 고른 글 전체라, 대회 상세의 '모두 보기'와 같은 범위는 FEED + competitionId\n"
            + "- 공개 대회만, 없거나 비공개면 404 COMPETITION_NOT_FOUND")
    @ApiErrorCodeExamples({ErrorCode.REQUIRED_PARAMETER, ErrorCode.COMPETITION_NOT_FOUND})
    @GetMapping
    public Page<BoardListResponse> getList(
            @Valid @ModelAttribute BoardListRequest boardListRequest,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        Page<BoardListResponse> result = boardService.getList(boardListRequest, pageable);
        // 검색 0건 기록은 목록 조회 트랜잭션이 끝난 뒤에 (#266)
        boardSearchMissService.recordIfNoPosts(boardListRequest, pageable, result.getTotalElements());
        boardStatsLoggingService.record(boardListRequest, pageable, result.getTotalElements());
        return result;
    }

    @Operation(summary = "게시글 단건 조회", description = "ID로 게시글을 조회합니다.\n\n"
            + "- 이 조회로는 조회수가 오르지 않습니다. 웹은 상세 화면을 열 때 POST /board/{id}/views 를 한 번 부릅니다 (#249)")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @GetMapping("/{id}")
    public BoardResponse getById(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글의 contentId)", required = true) @PathVariable(name = "id") Long id
    ) {
        return boardService.getById(id);
    }

    @Operation(summary = "게시글 생성", description = "새 게시글을 생성합니다. competitionId 로 공개 대회를 연결할 수 있습니다(선택, 카테고리와 무관).\n\n"
            + "- 내용은 선택. 생략 · 빈 값 · 공백만이면 \"\" 로 저장하고 응답 body 도 \"\"\n"
            + "- 제목 45자 · 본문 3,000자까지. 넘으면 400 R0002\n\n"
            + "중복 방지 (Idempotency-Key 헤더, 선택)\n"
            + "- 요청마다 UUID 등 고유한 값을 헤더로 보내면, 같은 키로 재시도 시 새 글을 만들지 않고 처음 만들어진 글을 그대로 반환합니다\n"
            + "- 키는 최대 128자, 보관 24시간\n"
            + "- 키 없이 보내면 기존처럼 매 요청마다 새 글이 생성됩니다")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.BOARD_CATEGORY_NOT_FOUND, ErrorCode.REQUIRED_PARAMETER, ErrorCode.WRONG_PARAMETER, ErrorCode.COMPETITION_NOT_FOUND})
    @PostMapping
    public BoardResponse create(
            @Valid @RequestBody BoardCreateRequest request,
            @Parameter(name = "Idempotency-Key", description = "중복 방지 키 (선택, 최대 128자). 같은 키로 재시도 시 처음 만든 글을 그대로 반환", required = false)
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        return boardService.create(request, idempotencyKey);
    }

    @Operation(summary = "게시글 수정", description = "게시글을 수정합니다.\n\n"
            + "- categoryId·title·body·tags 는 null 이면 그대로 둡니다\n"
            + "- body 를 빈 값 · 공백만으로 보내면 내용을 지웁니다(\"\" 저장). 내용은 선택\n"
            + "- competitionId 는 다릅니다: 보낸 값으로 교체하고 null·생략이면 연결을 해제합니다. 수정 화면은 상세 응답의 competitionId 를 항상 다시 보냅니다\n"
            + "- 지금 연결된 대회 id 를 그대로 보내면 대회가 비공개로 바뀌었어도 연결이 유지됩니다\n"
            + "- 제목 45자 · 본문 3,000자까지 (등록과 같음). 넘으면 400 R0002")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND, ErrorCode.BOARD_CATEGORY_NOT_FOUND, ErrorCode.WRONG_PARAMETER, ErrorCode.COMPETITION_NOT_FOUND})
    @PutMapping("/{id}")
    public BoardResponse update(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글의 contentId)", required = true) @PathVariable Long id,
            @Valid @RequestBody BoardUpdateRequest request
    ) {
        return boardService.update(id, request);
    }

    @Operation(summary = "게시글 삭제", description = "게시글을 삭제합니다.")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @DeleteMapping("/{id}")
    public void delete(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글의 contentId)", required = true) @PathVariable(name = "id") Long id
    ) {
        boardService.delete(id);
    }

    @Operation(summary = "게시글 조회수 올리기", description = "상세 화면을 열 때 한 번 부릅니다. 조회수를 1 올리고 올린 뒤 값을 반환합니다.\n\n"
            + "- 비로그인도 부를 수 있고, 부를 때마다 올라갑니다 (중복 방지 없음)\n"
            + "- 작성자 본인은 첫 1회만 셉니다 (그 뒤로는 올리지 않고 지금 값을 반환)\n"
            + "- 상세 조회와 같은 기준으로 볼 수 없는 글(없음 · 숨김 · 내가 신고)은 BOARD_NOT_FOUND")
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND})
    @PostMapping("/{id}/views")
    public ContentViewResponse increaseView(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글의 contentId)", required = true) @PathVariable Long id
    ) {
        return boardService.increaseView(id);
    }

    @Operation(summary = "게시물 좋아요 등록/취소", description = "게시물 좋아요를 등록/취소합니다. 컨텐츠 단위 기능이라 밸런스 게임의 contentId 로도 호출할 수 있습니다.")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.CONTENT_NOT_FOUND})
    @PutMapping("/like/{id}")
    public ContentLikeResponse like(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글/밸런스 게임 공통)", required = true) @PathVariable(name = "id") Long id
    ) {
        return contentService.like(id);
    }

    @Operation(summary = "게시물 저장/취소", description = "게시물을 저장/취소합니다. 게시글만 지원하며, 밸런스 게임 등 다른 컨텐츠는 저장할 수 없습니다.")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.CONTENT_NOT_FOUND, ErrorCode.CONTENT_SAVE_NOT_SUPPORTED})
    @PutMapping("/save/{id}")
    public ContentSaveResponse save(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글/밸런스 게임 공통)", required = true) @PathVariable(name = "id") Long id
    ) {
        return contentService.save(id);
    }

    @Operation(summary = "게시물 숨김/숨김해제", description = "게시물을 숨기거나 숨김 해제합니다. (true = 숨김, false = 숨김해제)")
    @LoginErrorExamples
    @ApiErrorCodeExamples({ErrorCode.BOARD_NOT_FOUND, ErrorCode.SELF_HIDE_NOT_ALLOWED})
    @PutMapping("/hide/{id}")
    public Boolean hide(
            @Parameter(name = "id", description = "컨텐츠 ID (게시글의 contentId)", required = true) @PathVariable(name = "id") Long id
    ) {
        return boardHideService.toggleHide(id);
    }

    @Operation(summary = "특정 사용자가 쓴 글 목록", description = "특정 사용자가 작성한 글 목록을 조회합니다. 비로그인 가능. 차단 관계이면 404 반환.")
    @ApiErrorCodeExamples({ErrorCode.USER_NOT_FOUND})
    @GetMapping("/user/{userId}")
    public Page<BoardListResponse> getUserBoardList(
            @Parameter(name = "userId", description = "조회할 사용자 ID", required = true) @PathVariable Long userId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return boardService.getUserBoardList(userId, pageable);
    }

    @Operation(summary = "내가 작성한 글 조회", description = "내가 작성한 글 목록을 조회합니다.")
    @LoginErrorExamples
    @GetMapping("/write")
    public Page<BoardListResponse> writeList(@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return boardService.getWriteList(pageable);
    }

    @Operation(summary = "내가 저장한 글 조회", description = "내가 저장한 글 목록을 조회합니다.")
    @LoginErrorExamples
    @GetMapping("/save")
    public Page<BoardListResponse> saveList(@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return boardService.getSaveList(pageable);
    }
}
