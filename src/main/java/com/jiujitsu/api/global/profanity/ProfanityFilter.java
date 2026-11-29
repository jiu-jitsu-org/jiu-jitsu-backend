package com.jiujitsu.api.global.profanity;

import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 금칙어 필터 (#310)
 * 글·댓글·태그·닉네임 등록 전 호출해 금칙어 포함 시 C0016 으로 거부합니다.
 *
 * <p>주짓수 기술 이름(초크·암바·넥 크랭크 등)과 주짓수 은어가 걸리지 않게 좁게 유지합니다.
 * "시발"은 복합어(시발점·시발역·다시발·역시발) 허용, 단독 사용은 차단합니다.
 */
@Component
public class ProfanityFilter {

    // 금칙어 목록 (#310: 새끼·보지·자지·졸라 제거, 개새끼는 유지)
    private static final List<String> BANNED_WORDS = List.of(
            // 한국어
            "씨발", "씨팔", "시팔", "ㅅㅂ",
            "개새끼",
            "병신", "ㅂㅅ",
            "창녀", "창년",
            "지랄",
            "존나",
            // 영어
            "fuck", "shit", "asshole", "bitch", "cunt"
    );

    // 시발 허용 복합어 (#310): 먼저 제거 후 시발이 남으면 차단
    private static final List<String> SIBAL_ALLOWLIST = List.of(
            "시발점", "시발역", "다시발", "역시발"
    );

    /**
     * 전달된 텍스트 중 금칙어가 포함된 것이 있으면 {@link ErrorCode#BANNED_WORD_DETECTED} 예외를 던집니다.
     * null 은 건너뜁니다.
     */
    public void validate(String... texts) {
        for (String text : texts) {
            if (text == null || text.isBlank()) continue;
            String lower = text.toLowerCase();

            for (String word : BANNED_WORDS) {
                if (lower.contains(word)) {
                    throw new ErrorException(ErrorCode.BANNED_WORD_DETECTED);
                }
            }

            // 허용 복합어를 먼저 제거한 뒤 시발이 남으면 금칙어
            String sibalStripped = lower;
            for (String allowed : SIBAL_ALLOWLIST) {
                sibalStripped = sibalStripped.replace(allowed, "");
            }
            if (sibalStripped.contains("시발")) {
                throw new ErrorException(ErrorCode.BANNED_WORD_DETECTED);
            }
        }
    }

    /**
     * 태그 목록을 {@link #validate(String...)} 와 같은 기준으로 검사합니다.
     * null 목록은 건너뜁니다.
     */
    public void validateTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) return;
        validate(tags.toArray(new String[0]));
    }
}
