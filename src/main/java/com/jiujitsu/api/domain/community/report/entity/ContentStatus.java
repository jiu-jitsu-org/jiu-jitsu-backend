package com.jiujitsu.api.domain.community.report.entity;

/**
 * 신고 대상 콘텐츠의 현재 상태.
 * USER 신고에는 해당 없음(null).
 */
public enum ContentStatus {
    NORMAL,  // 정상 노출 중
    HIDDEN,  // 숨김 처리됨 (관리자 처리 or 자동 숨김)
    DELETED  // 삭제됨 (관리자 삭제 or 소프트딜리트 or DB에서 없음)
}
