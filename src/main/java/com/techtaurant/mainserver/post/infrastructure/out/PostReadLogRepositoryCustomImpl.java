package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.PostReadLog.POST_READ_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.PostReadLogRecord;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PostReadLogRepositoryCustomImpl implements PostReadLogRepository {
    private final DSLContext dsl;

    @Override
    public PostReadLog save(PostReadLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(POST_READ_LOG)
                .set(POST_READ_LOG.ID, id)
                .set(POST_READ_LOG.POST_ID, log.getPostId())
                .set(POST_READ_LOG.USER_ID, requireNotNull(log.getUser().getId()))
                .set(POST_READ_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(POST_READ_LOG.UPDATED_AT_UTC, now)
                .onConflict(POST_READ_LOG.ID)
                .doUpdate()
                .set(POST_READ_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public void delete(PostReadLog log) {
        UUID id = log.getId();
        if (id != null) {
            dsl.deleteFrom(POST_READ_LOG).where(POST_READ_LOG.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(POST_READ_LOG).execute();
    }

    @Override
    public Optional<PostReadLog> findById(UUID id) {
        PostReadLogRecord record =
                dsl.selectFrom(POST_READ_LOG).where(POST_READ_LOG.ID.eq(id)).fetchOne();
        return Optional.ofNullable(record == null ? null : toPostReadLog(record));
    }

    @Override
    public PostReadLog findByPostIdAndUserId(UUID postId, UUID userId) {
        return flushThen(() -> {
            PostReadLogRecord record = dsl.selectFrom(POST_READ_LOG)
                    .where(POST_READ_LOG.POST_ID.eq(postId).and(POST_READ_LOG.USER_ID.eq(userId)))
                    .fetchOne();
            return record == null ? null : toPostReadLog(record);
        });
    }

    @Override
    public boolean existsByPostIdAndUserId(UUID postId, UUID userId) {
        return flushThen(() ->
                dsl.fetchExists(POST_READ_LOG, POST_READ_LOG.POST_ID.eq(postId).and(POST_READ_LOG.USER_ID.eq(userId))));
    }

    @Override
    public List<PostReadLog> findByUserIdAndPostIdIn(UUID userId, List<UUID> postIds) {
        if (postIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return flushThen(() -> dsl.selectFrom(POST_READ_LOG)
                    .where(POST_READ_LOG.USER_ID.eq(userId).and(POST_READ_LOG.POST_ID.in(postIds)))
                    .fetch()
                    .map(this::toPostReadLog));
        }
    }

    private <T> T flushThen(Supplier<T> query) {
        return query.get();
    }

    private PostReadLog toPostReadLog(PostReadLogRecord record) {
        PostReadLog postReadLog = PostReadLog.builder()
                .postId(requireNotNull(record.getPostId()))
                .user(userReference(requireNotNull(record.getUserId())))
                .build();
        postReadLog.setId(requireNotNull(record.getId()));
        postReadLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        postReadLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return postReadLog;
    }

    private User userReference(UUID userId) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(userId);
        return user;
    }
}
