package com.techtaurant.mainserver.comment.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.Comments.COMMENTS;
import static com.techtaurant.mainserver.jooq.tables.Posts.POSTS;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.comment.dto.CommentCursor;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.enums.CommentSortType;
import com.techtaurant.mainserver.jooq.tables.records.CommentsRecord;
import com.techtaurant.mainserver.jooq.tables.records.PostsRecord;
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SelectConditionStep;
import org.jooq.SelectLimitStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * 댓글 read model을 jOOQ로 조회한다.
 *
 * 반환 타입은 기존 서비스 계약을 유지하기 위해 엔티티를 사용하지만, 조회와 연관 데이터 조립은
 * 모두 하나의 jOOQ query 결과에서 수행한다.
 */
@Repository
@RequiredArgsConstructor
public class CommentRepositoryCustomImpl implements CommentRepository {
    private final DSLContext dsl;

    @Override
    public Comment save(Comment comment) {
        Instant now = Instant.now();
        UUID id = comment.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            comment.setId(id);
        }
        Comment parent = comment.getParent();
        UUID parentId = parent == null ? null : parent.getId();
        Instant deletedAt = comment.getDeletedAt();
        OffsetDateTime deletedAtUtc = deletedAt == null ? null : deletedAt.atOffset(ZoneOffset.UTC);
        if (dsl.fetchExists(COMMENTS, COMMENTS.ID.eq(id))) {
            // 좋아요수/대댓글수는 increment/decrement SQL이 원자적으로 소유하므로,
            // 댓글 수정과 소프트 삭제가 조회 시점 값을 그대로 덮어써 동시 증감을 유실시키지 않도록 UPDATE 대상에서 제외한다.
            dsl.update(COMMENTS)
                    .set(COMMENTS.CONTENT, comment.getContent())
                    .set(COMMENTS.POST_ID, requireNotNull(comment.getPost().getId()))
                    .set(COMMENTS.AUTHOR_ID, requireNotNull(comment.getAuthor().getId()))
                    .set(COMMENTS.PARENT_ID, parentId)
                    .set(COMMENTS.DEPTH, comment.getDepth())
                    .set(COMMENTS.DELETED_AT_UTC, deletedAtUtc)
                    .set(COMMENTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .where(COMMENTS.ID.eq(id))
                    .execute();
        } else {
            dsl.insertInto(COMMENTS)
                    .set(COMMENTS.ID, id)
                    .set(COMMENTS.CONTENT, comment.getContent())
                    .set(COMMENTS.POST_ID, requireNotNull(comment.getPost().getId()))
                    .set(COMMENTS.AUTHOR_ID, requireNotNull(comment.getAuthor().getId()))
                    .set(COMMENTS.PARENT_ID, parentId)
                    .set(COMMENTS.DEPTH, comment.getDepth())
                    .set(COMMENTS.LIKE_COUNT, comment.getLikeCount())
                    .set(COMMENTS.REPLY_COUNT, comment.getReplyCount())
                    .set(COMMENTS.DELETED_AT_UTC, deletedAtUtc)
                    .set(COMMENTS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .set(COMMENTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .execute();
            comment.setCreatedAt(now);
        }
        comment.setUpdatedAt(now);
        return comment;
    }

    @Override
    public List<Comment> saveAll(Iterable<Comment> comments) {
        List<Comment> savedComments = new ArrayList<>();
        for (Comment comment : comments) {
            savedComments.add(save(comment));
        }
        return savedComments;
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(COMMENTS).execute();
    }

    @Override
    public void incrementLikeCount(UUID commentId) {
        dsl.update(COMMENTS)
                .set(COMMENTS.LIKE_COUNT, COMMENTS.LIKE_COUNT.plus(1L))
                .where(COMMENTS.ID.eq(commentId))
                .execute();
    }

    @Override
    public void decrementLikeCount(UUID commentId) {
        dsl.update(COMMENTS)
                .set(COMMENTS.LIKE_COUNT, COMMENTS.LIKE_COUNT.minus(1L))
                .where(COMMENTS.ID.eq(commentId))
                .execute();
    }

    @Override
    public void incrementReplyCount(UUID commentId) {
        dsl.update(COMMENTS)
                .set(COMMENTS.REPLY_COUNT, COMMENTS.REPLY_COUNT.plus(1L))
                .where(COMMENTS.ID.eq(commentId))
                .execute();
    }

    @Override
    public void decrementReplyCount(UUID commentId) {
        dsl.update(COMMENTS)
                .set(
                        COMMENTS.REPLY_COUNT,
                        DSL.when(COMMENTS.REPLY_COUNT.gt(0L), COMMENTS.REPLY_COUNT.minus(1L))
                                .otherwise(0L))
                .where(COMMENTS.ID.eq(commentId))
                .execute();
    }

    @Override
    public List<Comment> findByPostIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID postId) {
        return flushThen(() -> fetchComments(COMMENTS.POST_ID.eq(postId).and(COMMENTS.DELETED_AT_UTC.isNull())))
                .stream()
                .sorted(Comparator.comparing(Comment::getCreatedAt))
                .toList();
    }

    @Override
    public Optional<Comment> findById(UUID id) {
        return flushThen(() -> {
            List<Comment> comments = fetchComments(COMMENTS.ID.eq(id));
            return Optional.ofNullable(comments.isEmpty() ? null : comments.get(0));
        });
    }

    @Override
    public boolean existsById(UUID id) {
        return flushThen(() -> dsl.fetchExists(COMMENTS, COMMENTS.ID.eq(id)));
    }

    @Override
    public List<Comment> findCommentsByIdsIncludingDeleted(List<UUID> commentIds) {
        if (commentIds.isEmpty()) {
            return Collections.emptyList();
        }

        return fetchComments(COMMENTS.ID.in(commentIds));
    }

    @Override
    public List<Comment> findParentCommentsIncludingDeletedWithConditions(
            UUID postId, CommentCursor cursor, int size, CommentSortType sortType) {
        return fetchComments(COMMENTS.POST_ID.eq(postId).and(COMMENTS.DEPTH.eq(0)), cursor, size, sortType);
    }

    @Override
    public List<Comment> findRepliesIncludingDeletedWithConditions(
            UUID parentId, CommentCursor cursor, int size, CommentSortType sortType) {
        return fetchComments(COMMENTS.PARENT_ID.eq(parentId).and(COMMENTS.DEPTH.eq(1)), cursor, size, sortType);
    }

    private List<Comment> fetchComments(Condition baseCondition) {
        return fetchCommentRows(baseCondition).stream().map(this::toComment).toList();
    }

    private List<Comment> fetchComments(
            Condition baseCondition, CommentCursor cursor, int size, CommentSortType sortType) {
        Condition cursorCondition = cursor == null ? null : buildCursorCondition(cursor, sortType);
        Condition whereCondition = cursorCondition == null ? baseCondition : baseCondition.and(cursorCondition);

        return fetchCommentRows(whereCondition, size, sortType).stream()
                .map(this::toComment)
                .toList();
    }

    private List<Record> fetchCommentRows(Condition baseCondition) {
        return dsl.select(COMMENTS.asterisk(), POSTS.asterisk(), USERS.asterisk())
                .from(COMMENTS)
                .join(POSTS)
                .on(COMMENTS.POST_ID.eq(POSTS.ID))
                .join(USERS)
                .on(COMMENTS.AUTHOR_ID.eq(USERS.ID))
                .where(baseCondition)
                .fetch();
    }

    private List<Record> fetchCommentRows(Condition whereCondition, int size, CommentSortType sortType) {
        SelectConditionStep<Record> query = dsl.select(COMMENTS.asterisk(), POSTS.asterisk(), USERS.asterisk())
                .from(COMMENTS)
                .join(POSTS)
                .on(COMMENTS.POST_ID.eq(POSTS.ID))
                .join(USERS)
                .on(COMMENTS.AUTHOR_ID.eq(USERS.ID))
                .where(whereCondition);

        SelectLimitStep<Record> orderedQuery =
                switch (sortType) {
                    case LATEST -> query.orderBy(COMMENTS.CREATED_AT_UTC.desc(), COMMENTS.ID.desc());
                    case LIKE -> query.orderBy(
                            COMMENTS.LIKE_COUNT.desc(), COMMENTS.CREATED_AT_UTC.desc(), COMMENTS.ID.desc());
                    case REPLY -> query.orderBy(
                            COMMENTS.REPLY_COUNT.desc(), COMMENTS.CREATED_AT_UTC.desc(), COMMENTS.ID.desc());
                };
        return orderedQuery.limit(size).fetch();
    }

    private Condition buildCursorCondition(CommentCursor cursor, CommentSortType sortType) {
        OffsetDateTime cursorInstant = cursor.getCreatedAt().atOffset(ZoneOffset.UTC);
        Condition timestampTieBreak = COMMENTS.CREATED_AT_UTC.eq(cursorInstant).and(COMMENTS.ID.lt(cursor.getId()));

        return switch (sortType) {
            case LATEST -> COMMENTS.CREATED_AT_UTC.lt(cursorInstant).or(timestampTieBreak);
            case LIKE -> COMMENTS.LIKE_COUNT
                    .lt(cursor.getSortValue())
                    .or(COMMENTS.LIKE_COUNT.eq(cursor.getSortValue()).and(COMMENTS.CREATED_AT_UTC.lt(cursorInstant)))
                    .or(COMMENTS.LIKE_COUNT.eq(cursor.getSortValue()).and(timestampTieBreak));
            case REPLY -> COMMENTS.REPLY_COUNT
                    .lt(cursor.getSortValue())
                    .or(COMMENTS.REPLY_COUNT.eq(cursor.getSortValue()).and(COMMENTS.CREATED_AT_UTC.lt(cursorInstant)))
                    .or(COMMENTS.REPLY_COUNT.eq(cursor.getSortValue()).and(timestampTieBreak));
        };
    }

    private Comment toComment(Record record) {
        CommentsRecord commentRecord = record.into(COMMENTS);
        PostsRecord postRecord = record.into(POSTS);
        User author = toUser(record.into(USERS));
        Post post = toPost(postRecord, author);

        UUID parentId = commentRecord.getParentId();
        OffsetDateTime deletedAtUtc = commentRecord.getDeletedAtUtc();
        Comment comment = Comment.builder()
                .content(requireNotNull(commentRecord.getContent()))
                .post(post)
                .author(author)
                .parent(parentId == null ? null : commentReference(parentId, post, author))
                .depth(requireNotNull(commentRecord.getDepth()))
                .likeCount(requireNotNull(commentRecord.getLikeCount()))
                .replyCount(requireNotNull(commentRecord.getReplyCount()))
                .deletedAt(deletedAtUtc == null ? null : deletedAtUtc.toInstant())
                .build();
        comment.setId(requireNotNull(commentRecord.getId()));
        comment.setCreatedAt(requireNotNull(commentRecord.getCreatedAtUtc()).toInstant());
        comment.setUpdatedAt(requireNotNull(commentRecord.getUpdatedAtUtc()).toInstant());
        return comment;
    }

    private <T> T flushThen(Supplier<T> query) {
        return query.get();
    }

    private Comment commentReference(UUID parentId, Post post, User author) {
        Comment comment =
                Comment.builder().content("").post(post).author(author).build();
        comment.setId(parentId);
        return comment;
    }

    private User toUser(UsersRecord record) {
        String profileImageUrl = record.getProfileImageUrl();
        User user = User.builder()
                .name(requireNotNull(record.getName()))
                .email(requireNotNull(record.getEmail()))
                .provider(OAuthProvider.valueOf(requireNotNull(record.getProvider())))
                .identifier(requireNotNull(record.getIdentifier()))
                .role(UserRole.valueOf(requireNotNull(record.getRole())))
                .profileImageUrl(profileImageUrl == null ? "" : profileImageUrl)
                .serviceProfileImageAttachmentId(record.getServiceProfileImageAttachmentId())
                .build();
        user.setId(requireNotNull(record.getId()));
        user.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        user.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return user;
    }

    private Post toPost(PostsRecord record, User author) {
        Post post = Post.builder()
                .title(requireNotNull(record.getTitle()))
                .content(requireNotNull(record.getContent()))
                .author(author)
                .viewCount(requireNotNull(record.getViewCount()))
                .likeCount(requireNotNull(record.getLikeCount()))
                .commentCount(requireNotNull(record.getCommentCount()))
                .thumbnailImage(record.getThumbnailImage())
                .status(PostStatusEnum.valueOf(requireNotNull(record.getStatus())))
                .build();
        post.setId(requireNotNull(record.getId()));
        post.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        post.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return post;
    }
}
