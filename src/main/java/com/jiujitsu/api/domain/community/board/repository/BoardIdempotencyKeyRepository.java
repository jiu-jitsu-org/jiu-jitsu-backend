package com.jiujitsu.api.domain.community.board.repository;

import com.jiujitsu.api.domain.community.board.entity.BoardIdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface BoardIdempotencyKeyRepository extends JpaRepository<BoardIdempotencyKey, Long> {

    Optional<BoardIdempotencyKey> findByKeyAndUserId(String key, Long userId);

    @Modifying
    @Query("DELETE FROM BoardIdempotencyKey k WHERE k.createdAt < :threshold")
    void deleteExpired(@Param("threshold") LocalDateTime threshold);
}
