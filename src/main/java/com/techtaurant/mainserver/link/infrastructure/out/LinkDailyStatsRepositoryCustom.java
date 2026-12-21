package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface LinkDailyStatsRepositoryCustom {
    LinkDailyStats save(LinkDailyStats stats);

    LinkDailyStats saveAndFlush(LinkDailyStats stats);

    void deleteAllInBatch();

    List<LinkDailyStats> findAll();

    int insertIfAbsent(UUID id, UUID linkId, LocalDate statDate);

    int incrementViewCount(UUID linkId, LocalDate statDate);

    int incrementLikeCount(UUID linkId, LocalDate statDate);

    int decrementLikeCount(UUID linkId, LocalDate statDate);

    int incrementSaveCount(UUID linkId, LocalDate statDate);

    int decrementSaveCount(UUID linkId, LocalDate statDate);

    List<LinkStatsAggregateProjection> aggregateStatsByLinkIds(List<UUID> linkIds);
}
