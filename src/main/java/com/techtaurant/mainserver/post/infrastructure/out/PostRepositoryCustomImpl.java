package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.Categories.CATEGORIES;
import static com.techtaurant.mainserver.jooq.tables.PostDailyStats.POST_DAILY_STATS;
import static com.techtaurant.mainserver.jooq.tables.PostTags.POST_TAGS;
import static com.techtaurant.mainserver.jooq.tables.Posts.POSTS;
import static com.techtaurant.mainserver.jooq.tables.Tags.TAGS;
import static com.techtaurant.mainserver.jooq.tables.UserBans.USER_BANS;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.jooq.tables.records.CategoriesRecord;
import com.techtaurant.mainserver.jooq.tables.records.PostDailyStatsRecord;
import com.techtaurant.mainserver.jooq.tables.records.PostsRecord;
import com.techtaurant.mainserver.jooq.tables.records.TagsRecord;
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord;
import com.techtaurant.mainserver.post.application.PostWithSortValue;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Result;
import org.jooq.TableField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** 게시물 목록/상세 read model을 jOOQ로 조립한다. */
@Repository
@RequiredArgsConstructor
public class PostRepositoryCustomImpl implements PostRepository {
    private static final char LIKE_ESCAPE_CHAR = '\\';

    private final DSLContext dsl;

    @Override
    public Post save(Post post) {
        Instant now = Instant.now();
        UUID postId = post.getId();
        if (postId == null) {
            postId = UuidCreator.getTimeOrderedEpoch();
            post.setId(postId);
        }
        if (dsl.fetchExists(POSTS, POSTS.ID.eq(postId))) {
            // 조회수/좋아요/댓글수는 increment/decrement SQL이 원자적으로 소유하므로,
            // 조회 시점 값을 그대로 덮어써 동시 증감을 유실시키지 않도록 UPDATE 대상에서 제외한다.
            dsl.update(POSTS)
                    .set(POSTS.TITLE, post.getTitle())
                    .set(POSTS.CONTENT, post.getContent())
                    .set(POSTS.AUTHOR_ID, requireNotNull(post.getAuthor().getId()))
                    .set(
                            POSTS.CATEGORY_ID,
                            post.getCategory() == null
                                    ? null
                                    : post.getCategory().getId())
                    .set(POSTS.THUMBNAIL_IMAGE, post.getThumbnailImage())
                    .set(POSTS.STATUS, postgresEnumValue("post_status", post.getStatus()))
                    .set(POSTS.CREATED_AT_UTC, post.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(POSTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .where(POSTS.ID.eq(postId))
                    .execute();
            syncPostTags(
                    postId,
                    post.getTags().stream()
                            .map(tag -> requireNotNull(tag.getId()))
                            .collect(Collectors.toCollection(LinkedHashSet::new)));
        } else {
            dsl.insertInto(POSTS)
                    .set(POSTS.ID, postId)
                    .set(POSTS.TITLE, post.getTitle())
                    .set(POSTS.CONTENT, post.getContent())
                    .set(POSTS.AUTHOR_ID, requireNotNull(post.getAuthor().getId()))
                    .set(
                            POSTS.CATEGORY_ID,
                            post.getCategory() == null
                                    ? null
                                    : post.getCategory().getId())
                    .set(POSTS.VIEW_COUNT, post.getViewCount())
                    .set(POSTS.LIKE_COUNT, post.getLikeCount())
                    .set(POSTS.COMMENT_COUNT, post.getCommentCount())
                    .set(POSTS.THUMBNAIL_IMAGE, post.getThumbnailImage())
                    .set(POSTS.STATUS, postgresEnumValue("post_status", post.getStatus()))
                    .set(POSTS.CREATED_AT_UTC, post.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(POSTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                    .execute();
            insertPostTags(
                    postId,
                    post.getTags().stream()
                            .map(tag -> requireNotNull(tag.getId()))
                            .toList());
        }
        post.setUpdatedAt(now);
        return post;
    }

    /**
     * 저장하려는 태그 집합과 현재 post_tags 행을 비교해 실제 변경분만 반영한다.
     * 태그를 건드리지 않는 저장에서 전체 삭제/재삽입이 나가면 같은 게시물을 저장하는 트랜잭션끼리
     * post_tags에서 서로를 대기하게 되므로, 델타만 적용해 불필요한 쓰기와 잠금 경합을 없앤다.
     */
    private void syncPostTags(UUID postId, Set<UUID> tagIds) {
        Set<UUID> currentTagIds = dsl
                .select(POST_TAGS.TAG_ID)
                .from(POST_TAGS)
                .where(POST_TAGS.POST_ID.eq(postId))
                .fetch(POST_TAGS.TAG_ID)
                .stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<UUID> removedTagIds = new LinkedHashSet<>(currentTagIds);
        removedTagIds.removeAll(tagIds);
        Set<UUID> addedTagIds = new LinkedHashSet<>(tagIds);
        addedTagIds.removeAll(currentTagIds);

        if (!removedTagIds.isEmpty()) {
            dsl.deleteFrom(POST_TAGS)
                    .where(POST_TAGS.POST_ID.eq(postId).and(POST_TAGS.TAG_ID.in(removedTagIds)))
                    .execute();
        }
        insertPostTags(postId, addedTagIds);
    }

    private void insertPostTags(UUID postId, Collection<UUID> tagIds) {
        for (UUID tagId : tagIds) {
            dsl.insertInto(POST_TAGS)
                    .set(POST_TAGS.POST_ID, postId)
                    .set(POST_TAGS.TAG_ID, tagId)
                    .execute();
        }
    }

    @Override
    public Post saveAndFlush(Post post) {
        return save(post);
    }

    @Override
    public List<Post> saveAll(Iterable<Post> posts) {
        List<Post> savedPosts = new ArrayList<>();
        for (Post post : posts) {
            savedPosts.add(save(post));
        }
        return savedPosts;
    }

    @Override
    public List<Post> saveAllAndFlush(Iterable<Post> posts) {
        return saveAll(posts);
    }

    @Override
    public void delete(Post post) {
        UUID postId = post.getId();
        if (postId != null) {
            deleteById(postId);
        }
    }

    @Override
    public void deleteAll(Iterable<Post> posts) {
        List<UUID> postIds = new ArrayList<>();
        for (Post post : posts) {
            UUID postId = post.getId();
            if (postId != null) {
                postIds.add(postId);
            }
        }
        postIds.forEach(this::deleteById);
    }

    @Override
    public void deleteAll() {
        deleteAllInBatch();
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(POSTS).execute();
    }

    @Override
    public List<Post> findAll() {
        return fetchPosts(dsl.select(POSTS.ID).from(POSTS).fetch(POSTS.ID).stream()
                .filter(Objects::nonNull)
                .toList());
    }

    @Override
    public Post getReferenceById(UUID id) {
        return findById(id).orElseThrow();
    }

    @Override
    public Instant updateThumbnailImage(UUID postId, UUID thumbnailAttachmentId) {
        OffsetDateTime now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
        dsl.update(POSTS)
                .set(POSTS.THUMBNAIL_IMAGE, thumbnailAttachmentId)
                .set(POSTS.UPDATED_AT_UTC, now)
                .where(POSTS.ID.eq(postId))
                .execute();
        return now.toInstant();
    }

    @Override
    public void incrementViewCount(UUID postId) {
        dsl.update(POSTS)
                .set(POSTS.VIEW_COUNT, POSTS.VIEW_COUNT.plus(1))
                .where(POSTS.ID.eq(postId))
                .execute();
    }

    @Override
    public void incrementLikeCount(UUID postId) {
        dsl.update(POSTS)
                .set(POSTS.LIKE_COUNT, POSTS.LIKE_COUNT.plus(1))
                .where(POSTS.ID.eq(postId))
                .execute();
    }

    @Override
    public void decrementLikeCount(UUID postId) {
        dsl.update(POSTS)
                .set(POSTS.LIKE_COUNT, POSTS.LIKE_COUNT.minus(1L))
                .where(POSTS.ID.eq(postId))
                .execute();
    }

    @Override
    public void incrementCommentCount(UUID postId) {
        dsl.update(POSTS)
                .set(POSTS.COMMENT_COUNT, POSTS.COMMENT_COUNT.plus(1))
                .where(POSTS.ID.eq(postId))
                .execute();
    }

    @Override
    public void decrementCommentCount(UUID postId) {
        dsl.update(POSTS)
                .set(
                        POSTS.COMMENT_COUNT,
                        DSL.when(POSTS.COMMENT_COUNT.gt(0L), POSTS.COMMENT_COUNT.minus(1L))
                                .otherwise(0L))
                .where(POSTS.ID.eq(postId))
                .execute();
    }

    @Override
    public Optional<Post> findById(UUID id) {
        return flushThen(() -> Optional.ofNullable(findPostDetailById(id)));
    }

    @Override
    public List<Post> findAllById(Iterable<UUID> ids) {
        return flushThen(() -> {
            List<UUID> postIds = new ArrayList<>();
            ids.forEach(postIds::add);
            return fetchPosts(postIds);
        });
    }

    @Override
    public boolean existsById(UUID id) {
        return flushThen(() -> dsl.fetchExists(POSTS, POSTS.ID.eq(id)));
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class RankedPostId {
        @NonNull
        UUID postId;

        long sortValue;
    }

    @Override
    public List<PostWithSortValue> findPostsWithConditions(
            PostCursor cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID authorId,
            List<PostStatusEnum> statuses,
            UUID categoryId,
            UUID visibleToUserId,
            List<UUID> tagIds,
            UUID viewerId,
            String keyword) {
        List<RankedPostId> rankedPostIds =
                switch (sortType) {
                    case LATEST, UPDATED -> findLatestPostIds(
                            cursor,
                            size,
                            period,
                            sortType,
                            authorId,
                            statuses,
                            categoryId,
                            visibleToUserId,
                            tagIds,
                            viewerId,
                            keyword);
                    default -> findStatRankedPostIds(
                            cursor,
                            size,
                            period,
                            sortType,
                            authorId,
                            statuses,
                            categoryId,
                            visibleToUserId,
                            tagIds,
                            viewerId,
                            keyword);
                };

        Map<UUID, Post> postsById = fetchPosts(
                        rankedPostIds.stream().map(RankedPostId::getPostId).toList())
                .stream()
                .collect(Collectors.toMap(
                        post -> Objects.requireNonNull(post.getId()),
                        post -> post,
                        (first, second) -> second,
                        LinkedHashMap::new));
        List<PostWithSortValue> postsWithSortValue = new ArrayList<>();
        for (RankedPostId ranked : rankedPostIds) {
            Post post = postsById.get(ranked.getPostId());
            if (post != null) {
                postsWithSortValue.add(PostWithSortValue.builder()
                        .post(post)
                        .sortValue(ranked.getSortValue())
                        .build());
            }
        }
        return postsWithSortValue;
    }

    @Override
    public Post findPostDetailByIdForViewer(UUID postId, UUID viewerId) {
        List<Post> posts = fetchPosts(List.of(postId), viewerId);
        return posts.isEmpty() ? null : posts.get(0);
    }

    @Override
    public List<Post> findAllByAuthorId(UUID authorId) {
        return fetchPosts(fetchPostIds(POSTS.AUTHOR_ID.eq(authorId)));
    }

    @Override
    public Post findPostDetailById(UUID postId) {
        List<Post> posts = fetchPosts(List.of(postId));
        return posts.isEmpty() ? null : posts.get(0);
    }

    @Override
    public List<Post> findDraftsByAuthorWithCursor(UUID authorId, Instant cursorUpdatedAt, UUID cursorId, int limit) {
        OffsetDateTime cursor = cursorUpdatedAt.atOffset(ZoneOffset.UTC);
        Condition afterCursor = POSTS.UPDATED_AT_UTC
                .lt(cursor)
                .or(POSTS.UPDATED_AT_UTC.eq(cursor).and(POSTS.ID.lt(cursorId)));

        return fetchPostsInOrder(dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.AUTHOR_ID
                        .eq(authorId)
                        .and(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.DRAFT)))
                        .and(afterCursor))
                .orderBy(POSTS.UPDATED_AT_UTC.desc(), POSTS.ID.desc())
                .limit(limit)
                .fetch(POSTS.ID));
    }

    @Override
    public List<Post> findDraftsByAuthorFirstPage(UUID authorId, int limit) {
        return fetchPostsInOrder(dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.AUTHOR_ID
                        .eq(authorId)
                        .and(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.DRAFT))))
                .orderBy(POSTS.UPDATED_AT_UTC.desc(), POSTS.ID.desc())
                .limit(limit)
                .fetch(POSTS.ID));
    }

    @Override
    public Post findPostByIdWithAuthor(UUID postId) {
        List<Post> posts = fetchPosts(List.of(postId));
        return posts.isEmpty() ? null : posts.get(0);
    }

    @Override
    public Post findPostByIdWithAuthorForUpdate(UUID postId) {
        UUID lockedPostId = dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.ID.eq(postId))
                .forUpdate()
                .fetchOne(POSTS.ID);
        if (lockedPostId == null) {
            return null;
        }

        List<Post> posts = fetchPosts(List.of(lockedPostId));
        return posts.isEmpty() ? null : posts.get(0);
    }

    @Override
    public List<PostForSitemap> findPostsForSitemap(UUID afterId, int limit) {
        return dsl.select(POSTS.ID, POSTS.UPDATED_AT_UTC)
                .from(POSTS)
                .where(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.PUBLISHED)))
                .and(afterId != null ? POSTS.ID.gt(afterId) : DSL.noCondition())
                .orderBy(POSTS.ID)
                .limit(limit)
                .fetch(record -> PostForSitemap.builder()
                        .id(requireNotNull(record.value1()))
                        .updatedAt(requireNotNull(record.value2()).toInstant())
                        .build());
    }

    @Override
    public List<Post> findPublishedPostsByIdIn(List<UUID> postIds) {
        return fetchPosts(fetchPostIds(
                POSTS.ID.in(postIds).and(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.PUBLISHED)))));
    }

    @Override
    public List<Post> findStaleDrafts(Instant before, int limit, UUID authorId) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.DRAFT)));
        conditions.add(POSTS.UPDATED_AT_UTC.lt(before.atOffset(ZoneOffset.UTC)));
        if (authorId != null) {
            conditions.add(POSTS.AUTHOR_ID.eq(authorId));
        }

        List<UUID> staleDraftIds =
                dsl.select(POSTS.ID).from(POSTS).where(DSL.and(conditions)).limit(limit).fetch(POSTS.ID).stream()
                        .filter(Objects::nonNull)
                        .toList();

        return fetchPosts(staleDraftIds);
    }

    private List<RankedPostId> findLatestPostIds(
            PostCursor cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID authorId,
            List<PostStatusEnum> statuses,
            UUID categoryId,
            UUID visibleToUserId,
            List<UUID> tagIds,
            UUID viewerId,
            String keyword) {
        TableField<PostsRecord, OffsetDateTime> sortField = temporalSortField(sortType);
        List<Condition> conditions = new ArrayList<>(
                baseConditions(authorId, statuses, categoryId, visibleToUserId, tagIds, viewerId, keyword));
        Integer days = period.getDays();
        if (days != null) {
            conditions.add(POSTS.CREATED_AT_UTC.ge(
                    Instant.now().minus(days.longValue(), ChronoUnit.DAYS).atOffset(ZoneOffset.UTC)));
        }
        if (cursor != null) {
            conditions.add(latestCursorCondition(cursor, sortField));
        }

        return dsl.select(POSTS.ID, sortField)
                .from(POSTS)
                .where(conditions)
                .orderBy(sortField.desc(), POSTS.ID.desc())
                .limit(size)
                .fetch(record -> RankedPostId.builder()
                        .postId(requireNotNull(record.get(POSTS.ID)))
                        .sortValue(requireNotNull(record.get(sortField))
                                .toInstant()
                                .toEpochMilli())
                        .build());
    }

    private List<RankedPostId> findStatRankedPostIds(
            PostCursor cursor,
            int size,
            PostPeriod period,
            PostSortType sortType,
            UUID authorId,
            List<PostStatusEnum> statuses,
            UUID categoryId,
            UUID visibleToUserId,
            List<UUID> tagIds,
            UUID viewerId,
            String keyword) {
        Field<Long> sortValue = dailyStatSum(sortType);
        List<Condition> conditions = new ArrayList<>(
                baseConditions(authorId, statuses, categoryId, visibleToUserId, tagIds, viewerId, keyword));
        Integer days = period.getDays();
        if (days != null) {
            conditions.add(POST_DAILY_STATS.STAT_DATE.ge(statsCutoffDate(days)));
        }
        Condition cursorCondition = cursor != null ? statsCursorCondition(cursor, sortValue) : null;

        return dsl.select(POSTS.ID, sortValue)
                .from(POSTS)
                .join(POST_DAILY_STATS)
                .on(POST_DAILY_STATS.POST_ID.eq(POSTS.ID))
                .where(conditions)
                .groupBy(POSTS.ID, POSTS.CREATED_AT_UTC)
                .having(cursorCondition != null ? cursorCondition : DSL.trueCondition())
                .orderBy(sortValue.desc(), POSTS.CREATED_AT_UTC.desc(), POSTS.ID.desc())
                .limit(size)
                .fetch(record -> RankedPostId.builder()
                        .postId(requireNotNull(record.get(POSTS.ID)))
                        .sortValue(requireNotNull(record.get(sortValue)))
                        .build());
    }

    private List<Condition> baseConditions(
            UUID authorId,
            List<PostStatusEnum> statuses,
            UUID categoryId,
            UUID visibleToUserId,
            List<UUID> tagIds,
            UUID viewerId,
            String keyword) {
        List<Condition> conditions = new ArrayList<>();
        conditions.add(visibilityCondition(statuses, visibleToUserId));
        if (authorId != null) {
            conditions.add(POSTS.AUTHOR_ID.eq(authorId));
        }
        if (categoryId != null) {
            conditions.add(POSTS.CATEGORY_ID.eq(categoryId));
        }
        if (keyword != null) {
            conditions.add(keywordCondition(keyword));
        }
        if (tagIds != null && !tagIds.isEmpty()) {
            conditions.add(DSL.exists(dsl.selectOne()
                    .from(POST_TAGS)
                    .where(POST_TAGS.POST_ID.eq(POSTS.ID).and(POST_TAGS.TAG_ID.in(tagIds)))));
        }
        if (viewerId != null) {
            conditions.add(DSL.notExists(dsl.selectOne()
                    .from(USER_BANS)
                    .where(USER_BANS.USER_ID.eq(viewerId).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID)))));
        }
        return conditions;
    }

    private Condition visibilityCondition(List<PostStatusEnum> statuses, UUID visibleToUserId) {
        if (visibleToUserId != null) {
            return POSTS.STATUS
                    .eq(postgresEnumValue("post_status", PostStatusEnum.PUBLISHED))
                    .or(POSTS.AUTHOR_ID
                            .eq(visibleToUserId)
                            .and(POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.PRIVATE))));
        } else if (statuses != null) {
            return POSTS.STATUS.in(statuses.stream()
                    .map(status -> postgresEnumValue("post_status", status))
                    .toList());
        } else {
            return POSTS.STATUS.eq(postgresEnumValue("post_status", PostStatusEnum.PUBLISHED));
        }
    }

    /**
     * 제목 또는 본문에 검색어가 포함된 게시물을 찾는 조건을 만든다.
     *
     * 양쪽 컬럼 모두 `lower(컬럼) LIKE ?` 형태로 고정한다. 이 형태여야 pg_bigm 도입 시
     * `GIN (lower(컬럼) gin_bigm_ops)` 표현식 인덱스가 그대로 매칭된다.
     * gin_bigm_ops는 LIKE만 지원하므로 ILIKE를 렌더링하는 likeIgnoreCase를 쓰면 인덱스를 타지 못한다.
     */
    private Condition keywordCondition(String keyword) {
        String pattern = "%" + escapeLikeWildcards(keyword.toLowerCase(Locale.ROOT)) + "%";

        return DSL.lower(POSTS.TITLE)
                .like(pattern, LIKE_ESCAPE_CHAR)
                .or(DSL.lower(POSTS.CONTENT).like(pattern, LIKE_ESCAPE_CHAR));
    }

    /** 검색어에 포함된 LIKE 와일드카드를 리터럴로 취급하도록 이스케이프한다. 역슬래시를 먼저 처리해야 이중 이스케이프를 피한다. */
    private String escapeLikeWildcards(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private Condition latestCursorCondition(PostCursor cursor, TableField<PostsRecord, OffsetDateTime> sortField) {
        OffsetDateTime cursorInstant = cursor.getCreatedAt().atOffset(ZoneOffset.UTC);
        return sortField.lt(cursorInstant).or(sortField.eq(cursorInstant).and(POSTS.ID.lt(cursor.getId())));
    }

    private Condition statsCursorCondition(PostCursor cursor, Field<Long> sortValue) {
        OffsetDateTime cursorInstant = cursor.getCreatedAt().atOffset(ZoneOffset.UTC);
        Condition sameSortValue = sortValue.eq(cursor.getSortValue());
        return sortValue
                .lt(cursor.getSortValue())
                .or(sameSortValue.and(POSTS.CREATED_AT_UTC.lt(cursorInstant)))
                .or(sameSortValue.and(POSTS.CREATED_AT_UTC.eq(cursorInstant)).and(POSTS.ID.lt(cursor.getId())));
    }

    private Field<Long> dailyStatSum(PostSortType sortType) {
        TableField<PostDailyStatsRecord, Long> countField =
                switch (sortType) {
                    case VIEW -> POST_DAILY_STATS.VIEW_COUNT;
                    case LIKE -> POST_DAILY_STATS.LIKE_COUNT;
                    case COMMENT -> POST_DAILY_STATS.COMMENT_COUNT;
                    case LATEST, UPDATED -> throw new ApiException(PostStatus.INVALID_SORT_TYPE);
                };
        return DSL.coalesce(DSL.sum(countField).cast(Long.class), 0L);
    }

    private TableField<PostsRecord, OffsetDateTime> temporalSortField(PostSortType sortType) {
        return switch (sortType) {
            case LATEST -> POSTS.CREATED_AT_UTC;
            case UPDATED -> POSTS.UPDATED_AT_UTC;
            case VIEW, LIKE, COMMENT -> throw new ApiException(PostStatus.INVALID_SORT_TYPE);
        };
    }

    private List<Post> fetchPosts(List<UUID> postIds) {
        return fetchPosts(postIds, null);
    }

    private List<Post> fetchPosts(List<UUID> postIds, UUID viewerId) {
        if (postIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<Condition> detailConditions = new ArrayList<>();
        detailConditions.add(POSTS.ID.in(postIds));
        if (viewerId != null) {
            detailConditions.add(DSL.notExists(dsl.selectOne()
                    .from(USER_BANS)
                    .where(USER_BANS.USER_ID.eq(viewerId).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID)))));
        }

        Result<Record> rows = dsl.select(POSTS.asterisk(), USERS.asterisk(), CATEGORIES.asterisk(), TAGS.asterisk())
                .from(POSTS)
                .join(USERS)
                .on(POSTS.AUTHOR_ID.eq(USERS.ID))
                .leftJoin(CATEGORIES)
                .on(POSTS.CATEGORY_ID.eq(CATEGORIES.ID))
                .leftJoin(POST_TAGS)
                .on(POST_TAGS.POST_ID.eq(POSTS.ID))
                .leftJoin(TAGS)
                .on(POST_TAGS.TAG_ID.eq(TAGS.ID))
                .where(detailConditions)
                .fetch();

        Map<UUID, List<Record>> rowsByPostId = rows.stream()
                .collect(Collectors.groupingBy(
                        row -> requireNotNull(row.get(POSTS.ID)), LinkedHashMap::new, Collectors.toList()));
        return rowsByPostId.values().stream().map(this::toPost).toList();
    }

    private <T> T flushThen(Supplier<T> query) {
        return query.get();
    }

    private List<UUID> fetchPostIds(Condition condition) {
        return dsl.select(POSTS.ID).from(POSTS).where(condition).fetch(POSTS.ID).stream()
                .filter(Objects::nonNull)
                .toList();
    }

    private List<Post> fetchPostsInOrder(List<UUID> postIds) {
        List<UUID> normalizedIds = postIds.stream().filter(Objects::nonNull).toList();
        Map<UUID, Post> postsById = fetchPosts(normalizedIds).stream()
                .collect(Collectors.toMap(
                        post -> Objects.requireNonNull(post.getId()),
                        post -> post,
                        (first, second) -> second,
                        LinkedHashMap::new));
        return normalizedIds.stream()
                .map(postsById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private void deleteById(UUID postId) {
        dsl.deleteFrom(POST_TAGS).where(POST_TAGS.POST_ID.eq(postId)).execute();
        dsl.deleteFrom(POSTS).where(POSTS.ID.eq(postId)).execute();
    }

    private Post toPost(List<Record> rows) {
        Record firstRow = rows.iterator().next();
        PostsRecord postRecord = firstRow.into(POSTS);
        User author = toUser(firstRow.into(USERS));
        CategoriesRecord categoryRecord = firstRow.into(CATEGORIES);
        Category category = categoryRecord.getId() != null ? toCategory(categoryRecord, author) : null;
        Set<Tag> tags = new LinkedHashSet<>();
        for (Record row : rows) {
            TagsRecord tagRecord = row.into(TAGS);
            if (tagRecord.getId() != null) {
                tags.add(toTag(tagRecord));
            }
        }

        Post post = Post.builder()
                .title(requireNotNull(postRecord.getTitle()))
                .content(requireNotNull(postRecord.getContent()))
                .author(author)
                .category(category)
                .tags(tags)
                .viewCount(requireNotNull(postRecord.getViewCount()))
                .likeCount(requireNotNull(postRecord.getLikeCount()))
                .commentCount(requireNotNull(postRecord.getCommentCount()))
                .thumbnailImage(postRecord.getThumbnailImage())
                .status(PostStatusEnum.valueOf(requireNotNull(postRecord.getStatus())))
                .build();
        post.setId(requireNotNull(postRecord.getId()));
        post.setCreatedAt(requireNotNull(postRecord.getCreatedAtUtc()).toInstant());
        post.setUpdatedAt(requireNotNull(postRecord.getUpdatedAtUtc()).toInstant());
        return post;
    }

    private User toUser(UsersRecord record) {
        User user = User.builder()
                .name(requireNotNull(record.getName()))
                .email(requireNotNull(record.getEmail()))
                .provider(OAuthProvider.valueOf(requireNotNull(record.getProvider())))
                .identifier(requireNotNull(record.getIdentifier()))
                .role(UserRole.valueOf(requireNotNull(record.getRole())))
                .profileImageUrl(record.getProfileImageUrl() == null ? "" : record.getProfileImageUrl())
                .serviceProfileImageAttachmentId(record.getServiceProfileImageAttachmentId())
                .build();
        user.setId(requireNotNull(record.getId()));
        user.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        user.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return user;
    }

    private Category toCategory(CategoriesRecord record, User owner) {
        Category category = Category.builder()
                .user(owner)
                .name(requireNotNull(record.getName()))
                .path(requireNotNull(record.getPath()))
                .depth(requireNotNull(record.getDepth()))
                .build();
        category.setId(requireNotNull(record.getId()));
        UUID parentId = record.getParentId();
        Category parent = null;
        if (parentId != null) {
            parent = Category.builder().user(owner).name("").path("").depth(1).build();
            parent.setId(parentId);
        }
        category.setParent(parent);
        category.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        category.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return category;
    }

    private Tag toTag(TagsRecord record) {
        Tag tag = Tag.builder().name(requireNotNull(record.getName())).build();
        tag.setId(requireNotNull(record.getId()));
        tag.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        tag.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return tag;
    }

    private LocalDate statsCutoffDate(int days) {
        return LocalDate.now(ZoneOffset.UTC).minusDays((long) days);
    }
}
