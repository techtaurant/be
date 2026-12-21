package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkDailyStatsRepository extends Repository<LinkDailyStats, UUID>, LinkDailyStatsRepositoryCustom {
    @Override
    LinkDailyStats save(LinkDailyStats stats);

    @Override
    LinkDailyStats saveAndFlush(LinkDailyStats stats);

    @Override
    void deleteAllInBatch();

    @Override
    List<LinkDailyStats> findAll();

    @Override
    int insertIfAbsent(UUID id, UUID linkId, LocalDate statDate);

    @Override
    int incrementViewCount(UUID linkId, LocalDate statDate);

    @Override
    int incrementLikeCount(UUID linkId, LocalDate statDate);

    @Override
    int decrementLikeCount(UUID linkId, LocalDate statDate);

    @Override
    int incrementSaveCount(UUID linkId, LocalDate statDate);

    @Override
    int decrementSaveCount(UUID linkId, LocalDate statDate);
}
