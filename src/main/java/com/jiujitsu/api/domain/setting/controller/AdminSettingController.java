package com.jiujitsu.api.domain.setting.controller;

import com.jiujitsu.api.domain.admin.service.AdminAuthenticationFacade;
import com.jiujitsu.api.domain.setting.dto.*;
import com.jiujitsu.api.domain.setting.service.AppSettingService;
import com.jiujitsu.api.domain.setting.service.BannedWordService;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.annotation.ApiErrorCodeExamples;
import com.jiujitsu.api.global.exception.annotation.CommonApiResponses;
import com.jiujitsu.api.global.security.annotation.AdminOnly;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "admin-setting-controller", description = "관리자 운영 설정 API")
@CommonApiResponses
@AdminOnly
@RestController
@RequestMapping("/admin/settings")
@RequiredArgsConstructor
public class AdminSettingController {

    private final BannedWordService bannedWordService;
    private final AppSettingService appSettingService;
    private final AdminAuthenticationFacade adminAuthFacade;

    // ── 금칙어 ────────────────────────────────────────────────────

    @Operation(summary = "금칙어 목록 조회", description = "등록된 금칙어 목록을 페이징 조회합니다.")
    @GetMapping("/banned-words")
    public Page<BannedWordResponse> getBannedWords(
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return bannedWordService.getList(pageable).map(BannedWordResponse::from);
    }

    @Operation(summary = "금칙어 등록", description = "새 금칙어를 등록합니다. 소문자로 정규화됩니다.")
    @ApiErrorCodeExamples({ErrorCode.REQUIRED_PARAMETER, ErrorCode.BANNED_WORD_ALREADY_EXISTS})
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping("/banned-words")
    public BannedWordResponse addBannedWord(@Valid @RequestBody BannedWordCreateRequest request) {
        return BannedWordResponse.from(bannedWordService.add(request.word(), adminAuthFacade.getCurrentAccount()));
    }

    @Operation(summary = "금칙어 삭제", description = "금칙어 ID로 삭제합니다.")
    @ApiErrorCodeExamples({ErrorCode.BANNED_WORD_NOT_FOUND})
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/banned-words/{id}")
    public void deleteBannedWord(
            @Parameter(description = "금칙어 ID") @PathVariable Long id
    ) {
        bannedWordService.delete(id);
    }

    // ── 운영 설정값 ───────────────────────────────────────────────

    @Operation(summary = "운영 설정값 전체 조회", description = "서버 운영 설정값 목록을 반환합니다.")
    @GetMapping("/operation")
    public List<AppSettingResponse> getSettings() {
        return appSettingService.getAll().stream().map(AppSettingResponse::from).toList();
    }

    @Operation(
            summary = "운영 설정값 수정",
            description = "settings 맵에 key-value 쌍으로 수정할 항목을 전달합니다. 존재하지 않는 key는 새로 생성됩니다."
    )
    @PatchMapping("/operation")
    public List<AppSettingResponse> updateSettings(@Valid @RequestBody AppSettingUpdateRequest request) {
        return appSettingService.update(request.settings(), adminAuthFacade.getCurrentAccount())
                .stream().map(AppSettingResponse::from).toList();
    }
}
