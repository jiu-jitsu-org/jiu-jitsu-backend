package com.jiujitsu.api.domain.community.board.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "board_idempotency_key",
        indexes = @Index(name = "idx_board_idempotency_key", columnList = "idempotency_key, user_id", unique = true)
)
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BoardIdempotencyKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String key;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "content_id", nullable = false)
    private Long contentId;

    @Column(nullable = false)
    private LocalDateTime createdAt;
}
