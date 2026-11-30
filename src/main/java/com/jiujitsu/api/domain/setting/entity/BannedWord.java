package com.jiujitsu.api.domain.setting.entity;

import com.jiujitsu.api.domain.admin.entity.Account;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 금칙어 (#310)
 * 어드민에서 등록/삭제 가능. ProfanityFilter 가 이 테이블을 참조한다.
 */
@Entity
@Table(name = "banned_words")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BannedWord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String word;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_account_id")
    private Account createdBy;

    public BannedWord(String word, Account createdBy) {
        this.word = word.toLowerCase();
        this.createdBy = createdBy;
        this.createdAt = LocalDateTime.now();
    }
}
