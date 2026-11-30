package com.jiujitsu.api.domain.setting.repository;

import com.jiujitsu.api.domain.setting.entity.BannedWord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface BannedWordRepository extends JpaRepository<BannedWord, Long> {

    boolean existsByWord(String word);

    @Query("SELECT b.word FROM BannedWord b")
    List<String> findAllWords();
}
