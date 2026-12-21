package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.PostViewLog.POST_VIEW_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.post.entity.PostViewLog;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PostViewLogRepositoryCustomImpl implements PostViewLogRepository {
    private final DSLContext dsl;

    @Override
    public PostViewLog save(PostViewLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(POST_VIEW_LOG)
                .set(POST_VIEW_LOG.ID, id)
                .set(POST_VIEW_LOG.POST_ID, requireNotNull(log.getPost().getId()))
                .set(
                        POST_VIEW_LOG.USER_ID,
                        log.getUser() == null ? null : log.getUser().getId())
                .set(POST_VIEW_LOG.IP_ADDRESS, log.getIpAddress())
                .set(POST_VIEW_LOG.USER_AGENT, log.getUserAgent())
                .set(POST_VIEW_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(POST_VIEW_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public List<UUID> findDistinctPostIdsByUserIdAndPostIdIn(UUID userId, List<UUID> postIds) {
        if (postIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl
                    .selectDistinct(POST_VIEW_LOG.POST_ID)
                    .from(POST_VIEW_LOG)
                    .where(POST_VIEW_LOG.USER_ID.eq(userId).and(POST_VIEW_LOG.POST_ID.in(postIds)))
                    .fetch(POST_VIEW_LOG.POST_ID)
                    .stream()
                    .filter(Objects::nonNull)
                    .toList();
        }
    }
}
