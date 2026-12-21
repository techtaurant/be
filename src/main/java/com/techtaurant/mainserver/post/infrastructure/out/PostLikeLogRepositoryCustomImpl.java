package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.PostLikeLog.POST_LIKE_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.PostLikeLogRecord;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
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
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.SelectConditionStep;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PostLikeLogRepositoryCustomImpl implements PostLikeLogRepository {
    private final DSLContext dsl;

    @Override
    public PostLikeLog save(PostLikeLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(POST_LIKE_LOG)
                .set(POST_LIKE_LOG.ID, id)
                .set(POST_LIKE_LOG.POST_ID, requireNotNull(log.getPost().getId()))
                .set(POST_LIKE_LOG.USER_ID, requireNotNull(log.getUser().getId()))
                .set(POST_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(POST_LIKE_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(POST_LIKE_LOG.UPDATED_AT_UTC, now)
                .onConflict(POST_LIKE_LOG.ID)
                .doUpdate()
                .set(POST_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(POST_LIKE_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public void delete(PostLikeLog log) {
        UUID id = log.getId();
        if (id != null) {
            dsl.deleteFrom(POST_LIKE_LOG).where(POST_LIKE_LOG.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(POST_LIKE_LOG).execute();
    }

    @Override
    public Optional<PostLikeLog> findById(UUID id) {
        PostLikeLogRecord record =
                dsl.selectFrom(POST_LIKE_LOG).where(POST_LIKE_LOG.ID.eq(id)).fetchOne();
        return Optional.ofNullable(record == null ? null : toPostLikeLog(record));
    }

    @Override
    public PostLikeLog findByPostIdAndUserId(UUID postId, UUID userId) {
        PostLikeLogRecord record = query(postId, userId).fetchOne();
        return record == null ? null : toPostLikeLog(record);
    }

    @Override
    public PostLikeLog findByPostIdAndUserIdForUpdate(UUID postId, UUID userId) {
        PostLikeLogRecord record = query(postId, userId).forUpdate().fetchOne();
        return record == null ? null : toPostLikeLog(record);
    }

    @Override
    public List<PostLikeLog> findByUserIdAndPostIdIn(UUID userId, List<UUID> postIds) {
        if (postIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(POST_LIKE_LOG)
                    .where(POST_LIKE_LOG.USER_ID.eq(userId).and(POST_LIKE_LOG.POST_ID.in(postIds)))
                    .fetch()
                    .map(this::toPostLikeLog);
        }
    }

    private SelectConditionStep<PostLikeLogRecord> query(UUID postId, UUID userId) {
        return dsl.selectFrom(POST_LIKE_LOG)
                .where(POST_LIKE_LOG.POST_ID.eq(postId).and(POST_LIKE_LOG.USER_ID.eq(userId)));
    }

    private PostLikeLog toPostLikeLog(PostLikeLogRecord record) {
        PostLikeLog postLikeLog = PostLikeLog.builder()
                .post(postReference(requireNotNull(record.getPostId())))
                .user(userReference(requireNotNull(record.getUserId())))
                .isLiked(requireNotNull(record.getIsLiked()))
                .build();
        postLikeLog.setId(requireNotNull(record.getId()));
        postLikeLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        postLikeLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return postLikeLog;
    }

    private Post postReference(UUID postId) {
        Post post = Post.builder()
                .title("")
                .content("")
                .author(userReference(postId))
                .build();
        post.setId(postId);
        return post;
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
