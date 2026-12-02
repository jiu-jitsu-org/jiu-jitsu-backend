package com.jiujitsu.api.domain.competition.repository;

import com.jiujitsu.api.domain.competition.entity.DeadlineNotification;
import com.jiujitsu.api.domain.competition.entity.DeadlineNotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface DeadlineNotificationRepository extends JpaRepository<DeadlineNotification, Long> {

    List<DeadlineNotification> findAllByStatus(DeadlineNotificationStatus status);

    // 오늘 마감 알림 대상 대회 수
    long countByDeadlineDateAndStatusIn(LocalDate deadlineDate, List<DeadlineNotificationStatus> statuses);

    List<DeadlineNotification> findAllByDeadlineDate(LocalDate deadlineDate);

    // 대회별 발송된 수신자 합계 [competitionId, sum(recipientCount)]
    @Query("""
            SELECT n.competition.id, SUM(n.recipientCount)
            FROM DeadlineNotification n
            WHERE n.competition.id IN :competitionIds AND n.status = 'SENT'
            GROUP BY n.competition.id
            """)
    List<Object[]> sumSentRecipientsByCompetitionIds(@Param("competitionIds") List<Long> competitionIds);
}
