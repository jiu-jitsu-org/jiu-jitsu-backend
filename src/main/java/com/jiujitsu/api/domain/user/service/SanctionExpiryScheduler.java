package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.user.entity.SanctionType;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserRepository;
import com.jiujitsu.api.domain.user.repository.UserSanctionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class SanctionExpiryScheduler {

    private final UserRepository userRepository;
    private final UserSanctionRepository sanctionRepository;

    /**
     * 매 10분마다 실행 — 일시정지 기간이 끝난 회원을 ACTIVE 로 되돌린다.
     * 영구차단(PERMANENT_BAN)은 endedAt 이 null 이라 만료 대상 아님.
     * WARNING 이 남아 있어도 차단 제재가 없으면 복구한다.
     */
    @Scheduled(fixedDelay = 600_000)
    @Transactional
    public void expireFinishedSuspensions() {
        List<User> suspended = userRepository.findByStatus(UserStatus.SUSPENDED);
        int restored = 0;
        for (User user : suspended) {
            boolean hasBlockingSanction = sanctionRepository.findActiveSanctions(user.getId()).stream()
                    .anyMatch(s -> s.getType() == SanctionType.SUSPENSION
                            || s.getType() == SanctionType.PERMANENT_BAN);
            if (!hasBlockingSanction) {
                user.restore();
                restored++;
            }
        }
        if (restored > 0) {
            log.info("정지 기간 만료 처리: {}명 복구", restored);
        }
    }
}
