package com.jiujitsu.api.domain.setting.service;

import com.jiujitsu.api.domain.admin.entity.Account;
import com.jiujitsu.api.domain.setting.entity.BannedWord;
import com.jiujitsu.api.domain.setting.repository.BannedWordRepository;
import com.jiujitsu.api.global.exception.ErrorCode;
import com.jiujitsu.api.global.exception.ErrorException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class BannedWordService {

    private final BannedWordRepository bannedWordRepository;

    // 인메모리 캐시 — 추가/삭제/시드 시 갱신
    private volatile List<String> cachedWords = Collections.emptyList();

    @PostConstruct
    public void loadCache() {
        refreshCache();
    }

    public void refreshCache() {
        cachedWords = Collections.unmodifiableList(bannedWordRepository.findAllWords());
    }

    /** ProfanityFilter 가 사용하는 단어 목록 */
    public List<String> getWords() {
        return cachedWords;
    }

    public Page<BannedWord> getList(Pageable pageable) {
        return bannedWordRepository.findAll(pageable);
    }

    @Transactional
    public BannedWord add(String word, Account operator) {
        String normalized = word.toLowerCase().strip();
        if (bannedWordRepository.existsByWord(normalized)) {
            throw new ErrorException(ErrorCode.BANNED_WORD_ALREADY_EXISTS);
        }
        BannedWord saved = bannedWordRepository.save(new BannedWord(normalized, operator));
        refreshCache();
        return saved;
    }

    @Transactional
    public void delete(Long id) {
        BannedWord word = bannedWordRepository.findById(id)
                .orElseThrow(() -> new ErrorException(ErrorCode.BANNED_WORD_NOT_FOUND));
        bannedWordRepository.delete(word);
        refreshCache();
    }

    /** LocalDataInitializer 에서 초기 금칙어 시드에 사용 */
    @Transactional
    public void seedIfAbsent(String word) {
        String normalized = word.toLowerCase().strip();
        if (!bannedWordRepository.existsByWord(normalized)) {
            bannedWordRepository.save(new BannedWord(normalized, null));
        }
    }
}
