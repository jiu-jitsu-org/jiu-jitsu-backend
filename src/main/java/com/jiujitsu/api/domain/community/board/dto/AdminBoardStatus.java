package com.jiujitsu.api.domain.community.board.dto;

public enum AdminBoardStatus {
    ALL,     // 전체
    NORMAL,  // 정상 (hiddenAt IS NULL)
    HIDDEN   // 숨김 (hiddenAt IS NOT NULL)
}
