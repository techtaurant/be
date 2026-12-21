package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkDailyStats.LINK_DAILY_STATS;
import static org.jooq.impl.DSL.coalesce;
import static org.jooq.impl.DSL.sum;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkDailyStatsRecord;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkDailyStats;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.TableField;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkDailyStatsRepositoryCustomImpl implements LinkDailyStatsRepository {
    private final DSLContext dsl;

    @Override
    public LinkDailyStats save(LinkDailyStats stats) {
        UUID id = stats.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            stats.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_DAILY_STATS)
                .set(LINK_DAILY_STATS.ID, id)
                .set(LINK_DAILY_STATS.LINK_ID, requireNotNull(stats.getLink().getId()))
                .set(LINK_DAILY_STATS.STAT_DATE, stats.getStatDate())
                .set(LINK_DAILY_STATS.VIEW_COUNT, stats.getViewCount())
                .set(LINK_DAILY_STATS.LIKE_COUNT, stats.getLikeCount())
                .set(LINK_DAILY_STATS.SAVE_COUNT, stats.getSaveCount())
                .set(LINK_DAILY_STATS.CREATED_AT_UTC, stats.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_DAILY_STATS.UPDATED_AT_UTC, now)
                .onConflict(LINK_DAILY_STATS.ID)
                .doUpdate()
                .set(LINK_DAILY_STATS.VIEW_COUNT, stats.getViewCount())
                .set(LINK_DAILY_STATS.LIKE_COUNT, stats.getLikeCount())
                .set(LINK_DAILY_STATS.SAVE_COUNT, stats.getSaveCount())
                .set(LINK_DAILY_STATS.UPDATED_AT_UTC, now)
                .execute();
        stats.setUpdatedAt(now.toInstant());
        return stats;
    }

    @Override
    public LinkDailyStats saveAndFlush(LinkDailyStats stats) {
        return save(stats);
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(LINK_DAILY_STATS).execute();
    }

    @Override
    public List<LinkDailyStats> findAll() {
        return dsl.selectFrom(LINK_DAILY_STATS).fetch().map(this::toLinkDailyStats);
    }

    @Override
    public int insertIfAbsent(UUID id, UUID linkId, LocalDate statDate) {
        return dsl.insertInto(LINK_DAILY_STATS)
                .set(LINK_DAILY_STATS.ID, id)
                .set(LINK_DAILY_STATS.LINK_ID, linkId)
                .set(LINK_DAILY_STATS.STAT_DATE, statDate)
                .set(LINK_DAILY_STATS.VIEW_COUNT, 0L)
                .set(LINK_DAILY_STATS.LIKE_COUNT, 0L)
                .set(LINK_DAILY_STATS.SAVE_COUNT, 0L)
                .set(LINK_DAILY_STATS.CREATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .set(LINK_DAILY_STATS.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .onConflict(LINK_DAILY_STATS.LINK_ID, LINK_DAILY_STATS.STAT_DATE)
                .doNothing()
                .execute();
    }

    @Override
    public int incrementViewCount(UUID linkId, LocalDate statDate) {
        return increment(linkId, statDate, LINK_DAILY_STATS.VIEW_COUNT, 1L);
    }

    @Override
    public int incrementLikeCount(UUID linkId, LocalDate statDate) {
        return increment(linkId, statDate, LINK_DAILY_STATS.LIKE_COUNT, 1L);
    }

    @Override
    public int decrementLikeCount(UUID linkId, LocalDate statDate) {
        return increment(linkId, statDate, LINK_DAILY_STATS.LIKE_COUNT, -1L);
    }

    @Override
    public int incrementSaveCount(UUID linkId, LocalDate statDate) {
        return increment(linkId, statDate, LINK_DAILY_STATS.SAVE_COUNT, 1L);
    }

    @Override
    public int decrementSaveCount(UUID linkId, LocalDate statDate) {
        return increment(linkId, statDate, LINK_DAILY_STATS.SAVE_COUNT, -1L);
    }

    private int increment(UUID linkId, LocalDate statDate, TableField<?, Long> field, long amount) {
        return dsl.update(LINK_DAILY_STATS)
                .set(field, field.plus(amount))
                .set(LINK_DAILY_STATS.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .where(LINK_DAILY_STATS.LINK_ID.eq(linkId).and(LINK_DAILY_STATS.STAT_DATE.eq(statDate)))
                .execute();
    }

    @Override
    public List<LinkStatsAggregateProjection> aggregateStatsByLinkIds(List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        }

        Field<Long> viewCount = coalesce(sum(LINK_DAILY_STATS.VIEW_COUNT), 0L).cast(Long.class);
        Field<Long> likeCount = coalesce(sum(LINK_DAILY_STATS.LIKE_COUNT), 0L).cast(Long.class);
        Field<Long> saveCount = coalesce(sum(LINK_DAILY_STATS.SAVE_COUNT), 0L).cast(Long.class);

        return dsl.select(LINK_DAILY_STATS.LINK_ID, viewCount, likeCount, saveCount)
                .from(LINK_DAILY_STATS)
                .where(LINK_DAILY_STATS.LINK_ID.in(linkIds))
                .groupBy(LINK_DAILY_STATS.LINK_ID)
                .fetch(record -> LinkStatsAggregate.builder()
                        .linkId(requireNotNull(record.get(LINK_DAILY_STATS.LINK_ID)))
                        .viewCount(requireNotNull(record.get(viewCount)))
                        .likeCount(requireNotNull(record.get(likeCount)))
                        .saveCount(requireNotNull(record.get(saveCount)))
                        .build());
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class LinkStatsAggregate implements LinkStatsAggregateProjection {
        @NonNull
        UUID linkId;

        long viewCount;

        long likeCount;

        long saveCount;

        @Override
        public UUID getLinkId() {
            return linkId;
        }

        @Override
        public long getViewCount() {
            return viewCount;
        }

        @Override
        public long getLikeCount() {
            return likeCount;
        }

        @Override
        public long getSaveCount() {
            return saveCount;
        }
    }

    private LinkDailyStats toLinkDailyStats(LinkDailyStatsRecord record) {
        Link link = Link.builder().title("").url("").summary("").build();
        link.setId(requireNotNull(record.getLinkId()));
        LinkDailyStats stats = LinkDailyStats.builder()
                .link(link)
                .statDate(requireNotNull(record.getStatDate()))
                .viewCount(requireNotNull(record.getViewCount()))
                .likeCount(requireNotNull(record.getLikeCount()))
                .saveCount(requireNotNull(record.getSaveCount()))
                .build();
        stats.setId(requireNotNull(record.getId()));
        stats.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        stats.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return stats;
    }
}
