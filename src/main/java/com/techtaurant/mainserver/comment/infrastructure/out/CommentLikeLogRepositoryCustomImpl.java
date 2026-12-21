package com.techtaurant.mainserver.comment.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.CommentLikeLog.COMMENT_LIKE_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.jooq.tables.records.CommentLikeLogRecord;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.SelectConditionStep;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CommentLikeLogRepositoryCustomImpl implements CommentLikeLogRepository {
    private final DSLContext dsl;

    @Override
    public CommentLikeLog save(CommentLikeLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(COMMENT_LIKE_LOG)
                .set(COMMENT_LIKE_LOG.ID, id)
                .set(
                        COMMENT_LIKE_LOG.COMMENT_ID,
                        requireNotNull(log.getComment().getId()))
                .set(COMMENT_LIKE_LOG.USER_ID, requireNotNull(log.getUser().getId()))
                .set(COMMENT_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(COMMENT_LIKE_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(COMMENT_LIKE_LOG.UPDATED_AT_UTC, now)
                .onConflict(COMMENT_LIKE_LOG.ID)
                .doUpdate()
                .set(COMMENT_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(COMMENT_LIKE_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public void delete(CommentLikeLog log) {
        UUID id = log.getId();
        if (id != null) {
            dsl.deleteFrom(COMMENT_LIKE_LOG).where(COMMENT_LIKE_LOG.ID.eq(id)).execute();
        }
    }

    @Override
    public CommentLikeLog findByCommentIdAndUserId(UUID commentId, UUID userId) {
        CommentLikeLogRecord record = query(commentId, userId).fetchOne();
        return record == null ? null : toCommentLikeLog(record);
    }

    @Override
    public CommentLikeLog findByCommentIdAndUserIdForUpdate(UUID commentId, UUID userId) {
        CommentLikeLogRecord record = query(commentId, userId).forUpdate().fetchOne();
        return record == null ? null : toCommentLikeLog(record);
    }

    @Override
    public List<CommentLikeLog> findByCommentIdInAndUserId(List<UUID> commentIds, UUID userId) {
        if (commentIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(COMMENT_LIKE_LOG)
                    .where(COMMENT_LIKE_LOG.COMMENT_ID.in(commentIds).and(COMMENT_LIKE_LOG.USER_ID.eq(userId)))
                    .fetch()
                    .map(record -> toCommentLikeLog(record));
        }
    }

    private SelectConditionStep<CommentLikeLogRecord> query(UUID commentId, UUID userId) {
        return dsl.selectFrom(COMMENT_LIKE_LOG)
                .where(COMMENT_LIKE_LOG.COMMENT_ID.eq(commentId).and(COMMENT_LIKE_LOG.USER_ID.eq(userId)));
    }

    private CommentLikeLog toCommentLikeLog(CommentLikeLogRecord record) {
        CommentLikeLog commentLikeLog = CommentLikeLog.builder()
                .comment(commentReference(requireNotNull(record.getCommentId())))
                .user(userReference(requireNotNull(record.getUserId())))
                .isLiked(requireNotNull(record.getIsLiked()))
                .build();
        commentLikeLog.setId(requireNotNull(record.getId()));
        commentLikeLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        commentLikeLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return commentLikeLog;
    }

    private Comment commentReference(UUID commentId) {
        Comment comment = Comment.builder()
                .content("")
                .post(Post.builder()
                        .title("")
                        .content("")
                        .author(userReference(commentId))
                        .build())
                .author(userReference(commentId))
                .build();
        comment.setId(commentId);
        return comment;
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
