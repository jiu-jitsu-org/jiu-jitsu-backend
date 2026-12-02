package com.jiujitsu.api.domain.statistics.dto;

import java.time.LocalDate;

public record CompetitionStatItem(
        Long competitionId,
        String name,
        LocalDate openDate,
        long interestCount,
        long viewCount,
        long linkedPostCount,
        long sentNotificationCount
) {}
