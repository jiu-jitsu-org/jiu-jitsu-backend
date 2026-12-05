package com.jiujitsu.api.domain.user.service;

import com.jiujitsu.api.domain.user.entity.SanctionType;
import com.jiujitsu.api.domain.user.entity.User;
import com.jiujitsu.api.domain.user.entity.UserSanction;
import com.jiujitsu.api.domain.user.entity.UserStatus;
import com.jiujitsu.api.domain.user.repository.UserSanctionRepository;
import com.jiujitsu.api.global.exception.SuspendedException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SuspensionGuard {

    private final UserSanctionRepository sanctionRepository;

    /**
     * 쓰기 작업 전 정지 여부 확인. 정지 중이면 SuspendedException 을 던진다.
     * WARNING 은 쓰기 차단 대상이 아니다.
     */
    @Transactional(readOnly = true)
    public void checkWriteAllowed(User user) {
        if (user.getStatus() != UserStatus.SUSPENDED) {
            return;
        }
        List<UserSanction> active = sanctionRepository.findActiveSanctions(user.getId());
        UserSanction blocking = active.stream()
                .filter(s -> s.getType() == SanctionType.SUSPENSION || s.getType() == SanctionType.PERMANENT_BAN)
                .findFirst()
                .orElse(null);
        if (blocking != null) {
            throw new SuspendedException(blocking.getEndedAt());
        }
    }
}
