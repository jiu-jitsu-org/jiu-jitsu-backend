package com.jiujitsu.api.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    /**
     * Bad Request
     */
    REQUIRED_PARAMETER(400, "R0001", "필수값이 입력되지 않았습니다. 다시 확인해 주세요."),
    WRONG_PARAMETER(400, "R0002", "잘못된 요청 데이터입니다. 다시 확인해 주세요."),
    NICKNAME_DUPLICATED(400, "R0003", "이미 사용중인 닉네임입니다."),
    NICKNAME_VALIDATION(400, "R0004", "잘못된 닉네임 형식입니다."),
    REQUIRED_PROFILE(400, "R0005", "프로필 등록 후 처리 가능합니다."),
    IMAGE_FILE_NOT_FOUND(404, "C0000", "존재하지 않는 이미지 파일입니다."),
    CONTENT_NOT_FOUND(404, "C0001", "존재하지 않는 게시물입니다."),
    BOARD_NOT_FOUND(404, "C0002", "존재하지 않는 게시글입니다."),
    BOARD_CATEGORY_NOT_FOUND(404, "C0003", "존재하지 않는 카테고리입니다."),
    COMMENT_NOT_FOUND(404, "C0004", "존재하지 않는 댓글입니다."),
    NOTICE_NOT_FOUND(404, "C0005", "존재하지 않는 알림입니다."),
    BALANCE_GAME_NOT_FOUND(404, "C0006", "존재하지 않는 밸런스 게임입니다."),
    BALANCE_GAME_CLOSED(400, "C0007", "이미 마감된 밸런스 게임입니다."),
    BALANCE_GAME_NOT_STARTED(400, "C0011", "아직 시작하지 않은 밸런스 게임입니다."),
    BALANCE_GAME_START_AT_NOT_BEFORE_END_AT(400, "C0012", "시작 일시는 마감 일시보다 앞이어야 합니다."),
    COMMENT_RESTORE_EXPIRED(400, "C0008", "복구 가능 시간이 만료됐습니다."),
    CONTENT_SAVE_NOT_SUPPORTED(400, "C0008", "저장할 수 없는 게시물입니다."),
    BALANCE_GAME_END_AT_MUST_BE_FUTURE(400, "C0009", "마감 일시는 미래 시간이어야 합니다."),
    BALANCE_GAME_DUPLICATE_DATE(409, "C0018", "해당 날짜에 이미 등록된 밸런스 게임이 있습니다."),
    COMPETITION_NOT_FOUND(404, "C0010", "존재하지 않는 대회입니다."),
    COMPETITION_LINK_NOT_FOUND(404, "C0013", "이 대회에 해당 종류의 링크가 없습니다."),
    COMPETITION_INFO_REPORT_NOT_FOUND(404, "C0014", "존재하지 않는 대회 정보 제보입니다."),
    COMPETITION_SOURCE_NOT_FOUND(404, "C0017", "대회 출처 정보가 없습니다."),
    COMPETITION_SOURCE_ALREADY_EXISTS(400, "R0018", "이 대회에 이미 출처가 연결되어 있습니다."),
    BOARD_NOT_LINKED_TO_COMPETITION(400, "R0019", "이 대회에 연결되지 않은 게시글입니다."),
    ANNOUNCEMENT_NOT_FOUND(404, "C0015", "존재하지 않는 공지입니다."),
    BANNED_WORD_DETECTED(400, "C0016", "금칙어가 포함되어 있습니다."),
    BANNED_WORD_NOT_FOUND(404, "S0001", "존재하지 않는 금칙어입니다."),
    BANNED_WORD_ALREADY_EXISTS(409, "S0002", "이미 등록된 금칙어입니다."),
    EMAIL_DUPLICATED(400, "R0006", "이미 사용중인 이메일입니다."),
    COMPETITION_PIN_LIMIT_EXCEEDED(400, "R0007", "대표 기록은 3개까지 고정할 수 있습니다."),
    COMPETITION_DUPLICATED(400, "R0008", "같은 연도에 같은 이름의 대회가 중복되었습니다."),
    COMPETITION_INVALID_EVENT_INFO(400, "R0009", "대회 일정·참가비 정보가 올바르지 않습니다."),
    COMPETITION_INFO_REPORT_LIMIT_EXCEEDED(400, "R0010", "같은 대회의 같은 항목은 하루 3번까지 제보할 수 있습니다."),
    COMPETITION_CATALOG_NOT_EDITABLE(400, "R0011", "자동완성용 대회는 수정할 수 없습니다. 대회 만들기로 정보를 채워 주세요."),
    COMPETITION_REQUIRED_FIELDS_MISSING(400, "R0012", "공개에 필요한 칸이 비어 있습니다. 비어 있는 칸을 채운 뒤 다시 공개해 주세요."),
    COMPETITION_CLUB_REGISTRATION_ONLY(400, "R0013", "도장(감독·코치)을 통해 신청하는 대회라 신청 링크를 넣을 수 없습니다."),
    COMPETITION_REGISTRATION_LINK_EXISTS(400, "R0014", "신청 링크가 있어 도장(감독·코치)을 통해 신청하는 접수 사이트로 바꿀 수 없습니다. 신청 링크를 먼저 지워 주세요."),
    // Spring 이 던지는 요청 오류 (#258). 없는 주소 · 지원하지 않는 메서드 · Content-Type
    API_NOT_FOUND(404, "R0015", "존재하지 않는 API 주소입니다."),
    METHOD_NOT_ALLOWED(405, "R0016", "지원하지 않는 요청 방식입니다."),
    UNSUPPORTED_MEDIA_TYPE(415, "R0017", "지원하지 않는 요청 형식입니다."),


    /**
     * 응답 에러
     */
    ENTITY_NOT_FOUND(404, "P0001", "데이터가 존재하지 않습니다."),
    FAILED_SIGNATURE(500, "P0002", "서명 생성 중 오류가 발생하였습니다."),
    FAILED_CDN_DELETE(500, "P0003", "CDN 이미지 삭제 중 오류가 발생하였습니다."),


    /**
     * 유저 에러
     */
    LOGIN_NOT_ACCESS(403, "U0001", "로그인이 필요한 서비스입니다. 로그인을 해주세요."),
    USER_NOT_FOUND(401, "U0002", "존재하지 않는 유저입니다."),
    PERMISSION_DENIED(403, "U0003", "권한이 없습니다."),
    USER_ALREADY_DEACTIVATED(400, "U0004", "이미 탈퇴 처리된 계정입니다."),
    USER_ACCOUNT_EXPIRED(400, "U0005", "탈퇴 후 30일이 지나 계정이 영구 삭제되었습니다."),
    SELF_BLOCK_NOT_ALLOWED(400, "U0006", "자기 자신을 차단할 수 없습니다."),
    SELF_REPORT_NOT_ALLOWED(400, "U0007", "자기 자신이나 자신의 게시물/댓글은 신고할 수 없습니다."),
    ALREADY_REPORTED(400, "U0008", "이미 신고한 대상입니다."),
    REPORT_NOT_FOUND(404, "U0009", "존재하지 않는 신고입니다."),
    SELF_HIDE_NOT_ALLOWED(400, "U0010", "자신의 게시물은 숨길 수 없습니다."),
    MEMBER_NOT_FOUND(404, "U0011", "존재하지 않는 회원입니다."),
    OWNER_REQUEST_NOT_FOUND(404, "U0012", "존재하지 않는 관장/사범 인증 신청입니다."),
    OWNER_REQUEST_NOT_PENDING(400, "U0013", "이미 처리된 관장/사범 인증 신청입니다."),
    SANCTION_NOT_FOUND(404, "U0014", "존재하지 않는 제재 내역입니다."),
    SANCTION_ALREADY_RELEASED(400, "U0015", "이미 해제된 제재입니다."),
    SANCTION_DURATION_REQUIRED(400, "U0016", "일시정지 제재는 durationDays가 필요합니다."),
    USER_SUSPENDED(403, "U0017", "정지된 계정입니다. 쓰기 기능이 제한됩니다."),
    PROFILE_NOT_FOUND(404, "U0011", "존재하지 않는 회원입니다."),
    /**
     * 인증 에러
     */
    NO_TOKEN(400, "A0001", "토큰이 존재하지 않습니다."),
    NOT_MATCH_CATEGORY(400, "A0002", "잘못된 유형의 토큰입니다."),
    TOKEN_EXPIRED(403, "A0003", "만료된 토큰입니다."),
    TOKEN_NOT_EXPIRED(403, "A0005", "아직 토큰이 만료되지 않았습니다."),
    INVALID_TOKEN(401, "A0006", "유효하지 않은 토큰입니다."),
    UNAUTHENTICATED_USER(401, "A0007", "인증정보가 등록되지 않았습니다. 서버에 문의해 주세요."),
    FAIL_CREATE_REVOKE_TOKEN(500, "A0008", "revoke Token 생성에 실패했습니다."),
    INVALID_REFRESH_TOKEN(401, "A0009", "유효하지 않은 refresh token입니다. 재로그인 해 주세요."),
    KEY_PARSING_ERROR(401, "A0010", "인증 키 파싱 중 오류가 발생하였습니다."),
    AUTHENTICATION_FAILED(401, "A0011", "인증에 실패하였습니다."),

    /**
     * 앱 버전 조회 에러
     */
    NO_APP_VERSION_DATA(400, "V0001", "데이터가 존재하지 않습니다."),
    APP_VERSION_MIN_EXCEEDS_NOW(400, "V0002", "최소 버전이 최신 버전보다 클 수 없습니다."),
    APP_NOTICE_NOT_FOUND(404, "V0003", "존재하지 않는 앱 공지입니다."),

    /**
     * 서버 에러
     */
    INVALID_DATA_FORMAT(400, "SY001", "잘못된 요청 데이터입니다."),
    SERVER_ERROR(500, "SY002", "알 수 없는 에러가 발생했습니다. 서버에 문의해 주세요.");

    private final int status;
    private final String code;
    private final String message;
}
