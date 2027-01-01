package com.techtaurant.mainserver.post.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.PostCoauthors.Companion.POST_COAUTHORS
import com.techtaurant.mainserver.jooq.tables.PostDailyStats.Companion.POST_DAILY_STATS
import com.techtaurant.mainserver.jooq.tables.PostTags.Companion.POST_TAGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.jooq.tables.records.CategoriesRecord
import com.techtaurant.mainserver.jooq.tables.records.PostsRecord
import com.techtaurant.mainserver.jooq.tables.records.TagsRecord
import com.techtaurant.mainserver.post.application.PostWithSortValue
import com.techtaurant.mainserver.post.dto.PostCursor
import com.techtaurant.mainserver.post.dto.PostForMessageSummary
import com.techtaurant.mainserver.post.dto.PostForSitemap
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.toUser
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.TableField
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Optional
import java.util.UUID

private const val MESSAGE_SUMMARY_PREVIEW_LENGTH = 300

/** 게시물 목록/상세 read model을 jOOQ로 조립한다. */
@Repository
class PostJooqRepository(
    private val dsl: DSLContext,
) : PostRepository {
    override fun save(post: Post): Post {
        val now = Instant.now()
        val postId = post.id ?: UuidCreator.getTimeOrderedEpoch().also { post.id = it }
        if (dsl.fetchExists(POSTS, POSTS.ID.eq(postId))) {
            // 조회수/좋아요/댓글수는 increment/decrement SQL이 원자적으로 소유하므로,
            // 조회 시점 값을 그대로 덮어써 동시 증감을 유실시키지 않도록 UPDATE 대상에서 제외한다.
            dsl.update(POSTS)
                .set(POSTS.TITLE, post.title)
                .set(POSTS.SUBTITLE, post.subtitle)
                .set(POSTS.CONTENT, post.content)
                .set(POSTS.AUTHOR_ID, requireNotNull(post.author.id))
                .set(POSTS.CATEGORY_ID, post.category?.id)
                .set(POSTS.THUMBNAIL_IMAGE, post.thumbnailImage)
                .set(POSTS.STATUS, post.status)
                .set(POSTS.ORGANIZATION_ID, post.organizationId)
                .set(POSTS.CREATED_AT_UTC, post.createdAt.atOffset(ZoneOffset.UTC))
                .set(POSTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .where(POSTS.ID.eq(postId))
                .execute()
            syncPostTags(postId, post.tags.map { requireNotNull(it.id) }.toSet())
        } else {
            dsl.insertInto(POSTS)
                .set(POSTS.ID, postId)
                .set(POSTS.TITLE, post.title)
                .set(POSTS.SUBTITLE, post.subtitle)
                .set(POSTS.CONTENT, post.content)
                .set(POSTS.AUTHOR_ID, requireNotNull(post.author.id))
                .set(POSTS.CATEGORY_ID, post.category?.id)
                .set(POSTS.VIEW_COUNT, post.viewCount)
                .set(POSTS.LIKE_COUNT, post.likeCount)
                .set(POSTS.COMMENT_COUNT, post.commentCount)
                .set(POSTS.THUMBNAIL_IMAGE, post.thumbnailImage)
                .set(POSTS.STATUS, post.status)
                .set(POSTS.ORGANIZATION_ID, post.organizationId)
                .set(POSTS.CREATED_AT_UTC, post.createdAt.atOffset(ZoneOffset.UTC))
                .set(POSTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute()
            insertPostTags(postId, post.tags.map { requireNotNull(it.id) })
        }
        post.updatedAt = now
        return post
    }

    /**
     * 저장하려는 태그 집합과 현재 post_tags 행을 비교해 실제 변경분만 반영한다.
     * 태그를 건드리지 않는 저장에서 전체 삭제/재삽입이 나가면 같은 게시물을 저장하는 트랜잭션끼리
     * post_tags에서 서로를 대기하게 되므로, 델타만 적용해 불필요한 쓰기와 잠금 경합을 없앤다.
     */
    private fun syncPostTags(
        postId: UUID,
        tagIds: Set<UUID>,
    ) {
        val currentTagIds =
            dsl.select(POST_TAGS.TAG_ID)
                .from(POST_TAGS)
                .where(POST_TAGS.POST_ID.eq(postId))
                .fetch(POST_TAGS.TAG_ID)
                .filterNotNull()
                .toSet()
        val removedTagIds = currentTagIds - tagIds
        val addedTagIds = tagIds - currentTagIds

        if (removedTagIds.isNotEmpty()) {
            dsl.deleteFrom(POST_TAGS).where(POST_TAGS.POST_ID.eq(postId).and(POST_TAGS.TAG_ID.`in`(removedTagIds))).execute()
        }
        insertPostTags(postId, addedTagIds)
    }

    private fun insertPostTags(
        postId: UUID,
        tagIds: Collection<UUID>,
    ) {
        tagIds.forEach { tagId ->
            dsl.insertInto(POST_TAGS)
                .set(POST_TAGS.POST_ID, postId)
                .set(POST_TAGS.TAG_ID, tagId)
                .execute()
        }
    }

    override fun saveAndFlush(post: Post): Post = save(post)

    override fun saveAll(posts: Iterable<Post>): List<Post> = posts.map(::save)

    override fun saveAllAndFlush(posts: Iterable<Post>): List<Post> = saveAll(posts)

    override fun delete(post: Post) {
        post.id?.let(::deleteById)
    }

    override fun deleteAll(posts: Iterable<Post>) {
        posts.mapNotNull(Post::id).forEach(::deleteById)
    }

    override fun deleteAll() {
        deleteAllInBatch()
    }

    override fun deleteAllInBatch() {
        dsl.deleteFrom(POSTS).execute()
    }

    override fun findAll(): List<Post> = fetchPosts(dsl.select(POSTS.ID).from(POSTS).fetch(POSTS.ID).filterNotNull())

    override fun getReferenceById(id: UUID): Post = findById(id).orElseThrow()

    override fun updateThumbnailImage(
        postId: UUID,
        thumbnailAttachmentId: UUID?,
    ): Instant {
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC)
        dsl.update(POSTS)
            .set(POSTS.THUMBNAIL_IMAGE, thumbnailAttachmentId)
            .set(POSTS.UPDATED_AT_UTC, now)
            .where(POSTS.ID.eq(postId))
            .execute()
        return now.toInstant()
    }

    override fun incrementViewCount(postId: UUID) {
        dsl.update(POSTS).set(POSTS.VIEW_COUNT, POSTS.VIEW_COUNT.plus(1)).where(POSTS.ID.eq(postId)).execute()
    }

    override fun incrementLikeCount(postId: UUID) {
        dsl.update(POSTS).set(POSTS.LIKE_COUNT, POSTS.LIKE_COUNT.plus(1)).where(POSTS.ID.eq(postId)).execute()
    }

    override fun decrementLikeCount(postId: UUID) {
        dsl.update(POSTS)
            .set(POSTS.LIKE_COUNT, POSTS.LIKE_COUNT.minus(1L))
            .where(POSTS.ID.eq(postId))
            .execute()
    }

    override fun incrementCommentCount(postId: UUID) {
        dsl.update(POSTS).set(POSTS.COMMENT_COUNT, POSTS.COMMENT_COUNT.plus(1)).where(POSTS.ID.eq(postId)).execute()
    }

    override fun decrementCommentCount(postId: UUID) {
        dsl.update(POSTS)
            .set(POSTS.COMMENT_COUNT, DSL.`when`(POSTS.COMMENT_COUNT.gt(0L), POSTS.COMMENT_COUNT.minus(1L)).otherwise(0L))
            .where(POSTS.ID.eq(postId))
            .execute()
    }

    override fun findById(id: UUID): Optional<Post> = flushThen { Optional.ofNullable(findPostDetailById(id)) }

    override fun findAllById(ids: Iterable<UUID>): List<Post> = flushThen { fetchPosts(ids.toList()) }

    override fun existsById(id: UUID): Boolean = flushThen { dsl.fetchExists(POSTS, POSTS.ID.eq(id)) }

    override fun existsByIdForKeyShare(id: UUID): Boolean =
        dsl.select(POSTS.ID).from(POSTS).where(POSTS.ID.eq(id)).forKeyShare().fetchOne() != null

    private data class RankedPostId(
        val postId: UUID,
        val sortValue: Long,
    )

    override fun findPostsWithConditions(
        cursor: PostCursor?,
        size: Int,
        period: PostPeriod,
        sortType: PostSortType,
        authorId: UUID?,
        statuses: List<PostStatusEnum>?,
        categoryId: UUID?,
        visibleToUserId: UUID?,
        tagIds: List<UUID>?,
        viewerId: UUID?,
        keyword: String?,
        organizationId: UUID?,
        publishTarget: PostPublishTarget?,
    ): List<PostWithSortValue> {
        val rankedPostIds =
            when (sortType) {
                PostSortType.LATEST, PostSortType.UPDATED ->
                    findLatestPostIds(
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
                        keyword,
                        organizationId,
                        publishTarget,
                    )
                else ->
                    findStatRankedPostIds(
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
                        keyword,
                        organizationId,
                        publishTarget,
                    )
            }

        val postsById = fetchPosts(rankedPostIds.map(RankedPostId::postId)).associateBy { it.id!! }
        return rankedPostIds.mapNotNull { ranked ->
            postsById[ranked.postId]?.let { post -> PostWithSortValue(post, ranked.sortValue) }
        }
    }

    override fun countVisiblePostsByOrganizationIds(
        organizationIds: List<UUID>,
        viewerId: UUID?,
    ): Map<UUID, Long> {
        if (organizationIds.isEmpty()) {
            return emptyMap()
        }
        val postCountByOrganizationId =
            dsl.select(POSTS.ORGANIZATION_ID, DSL.count())
                .from(POSTS)
                .where(POSTS.ORGANIZATION_ID.`in`(organizationIds))
                .and(visibleToViewerCondition(viewerId))
                .groupBy(POSTS.ORGANIZATION_ID)
                .fetch()
                .associate { it.value1() to it.value2().toLong() }
        return organizationIds.associateWith { postCountByOrganizationId[it] ?: 0L }
    }

    override fun countVisiblePostsByUserId(
        userId: UUID,
        viewerId: UUID?,
    ): Map<PostPublishTarget, Long> {
        val postCountByTarget =
            PostPublishTarget.entries.associateWith { publishTarget ->
                DSL.field(DSL.selectCount().from(POSTS).where(visiblePublishTargetCondition(userId, publishTarget, viewerId)))
            }
        val postCounts = dsl.select(postCountByTarget.values).fetchSingle()
        return postCountByTarget.mapValues { (_, postCount) -> requireNotNull(postCounts[postCount]).toLong() }
    }

    override fun countVisiblePostsByTagId(
        tagId: UUID,
        viewerId: UUID?,
    ): Long {
        val conditions =
            baseConditions(
                authorId = null,
                statuses = null,
                categoryId = null,
                visibleToUserId = viewerId,
                tagIds = listOf(tagId),
                viewerId = viewerId,
                keyword = null,
                organizationId = null,
                publishTarget = null,
            )
        return dsl.fetchCount(POSTS, conditions).toLong()
    }

    override fun findPostDetailByIdForViewer(
        postId: UUID,
        viewerId: UUID?,
    ): Post? {
        return fetchPosts(listOf(postId), viewerId).firstOrNull()
    }

    override fun findAllByAuthorId(authorId: UUID): List<Post> {
        val postIds =
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.AUTHOR_ID.eq(authorId))
                .orderBy(POSTS.ID)
                .forUpdate()
                .fetch(POSTS.ID)

        return fetchPostsInOrder(postIds)
    }

    override fun findPostDetailById(postId: UUID): Post? = fetchPosts(listOf(postId)).firstOrNull()

    override fun findDraftsByAuthorWithCursor(
        authorId: UUID,
        cursorUpdatedAt: Instant,
        cursorId: UUID,
        limit: Int,
    ): List<Post> {
        val cursor = cursorUpdatedAt.atOffset(ZoneOffset.UTC)
        val afterCursor =
            POSTS.UPDATED_AT_UTC.lt(cursor)
                .or(POSTS.UPDATED_AT_UTC.eq(cursor).and(POSTS.ID.lt(cursorId)))

        return fetchPostsInOrder(
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(
                    POSTS.AUTHOR_ID.eq(authorId)
                        .and(POSTS.STATUS.eq(PostStatusEnum.DRAFT))
                        .and(afterCursor),
                )
                .orderBy(POSTS.UPDATED_AT_UTC.desc(), POSTS.ID.desc())
                .limit(limit)
                .fetch(POSTS.ID),
        )
    }

    override fun findDraftsByAuthorFirstPage(
        authorId: UUID,
        limit: Int,
    ): List<Post> =
        fetchPostsInOrder(
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.AUTHOR_ID.eq(authorId).and(POSTS.STATUS.eq(PostStatusEnum.DRAFT)))
                .orderBy(POSTS.UPDATED_AT_UTC.desc(), POSTS.ID.desc())
                .limit(limit)
                .fetch(POSTS.ID),
        )

    override fun findPostByIdWithAuthor(postId: UUID): Post? = fetchPosts(listOf(postId)).firstOrNull()

    override fun findPostByIdWithAuthorForNoKeyUpdate(postId: UUID): Post? {
        val lockedPostId =
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.ID.eq(postId))
                .forNoKeyUpdate()
                .fetchOne(POSTS.ID)
                ?: return null

        return findPostByIdWithAuthor(lockedPostId)
    }

    override fun findPostByIdWithAuthorForUpdate(postId: UUID): Post? {
        val lockedPostId =
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(POSTS.ID.eq(postId))
                .forUpdate()
                .fetchOne(POSTS.ID)
                ?: return null

        return fetchPosts(listOf(lockedPostId)).firstOrNull()
    }

    override fun findPostsForSitemap(
        afterId: UUID?,
        limit: Int,
    ): List<PostForSitemap> =
        dsl.select(POSTS.ID, POSTS.UPDATED_AT_UTC)
            .from(POSTS)
            .where(POSTS.STATUS.eq(PostStatusEnum.PUBLISHED))
            .and(afterId?.let { POSTS.ID.gt(it) } ?: DSL.noCondition())
            .orderBy(POSTS.ID)
            .limit(limit)
            .fetch { PostForSitemap(requireNotNull(it.value1()), requireNotNull(it.value2()).toInstant()) }

    override fun findPostsForMessageSummary(postIds: Collection<UUID>): List<PostForMessageSummary> {
        val contentPreview = DSL.left(POSTS.CONTENT, MESSAGE_SUMMARY_PREVIEW_LENGTH)
        val characterCount = DSL.charLength(POSTS.CONTENT)
        val referencedAttachmentIds =
            DSL.field(
                "ARRAY(SELECT (regexp_matches({0}, {1}, 'g'))[1])",
                SQLDataType.CLOB.array(),
                POSTS.CONTENT,
                DSL.value(Post.ATTACHMENT_ID_PATTERN.pattern),
            )

        return dsl.select(POSTS.ID, POSTS.TITLE, POSTS.SUBTITLE, POSTS.ORGANIZATION_ID, POSTS.THUMBNAIL_IMAGE, CATEGORIES.PATH)
            .select(contentPreview, characterCount, referencedAttachmentIds)
            .from(POSTS)
            .leftJoin(CATEGORIES).on(CATEGORIES.ID.eq(POSTS.CATEGORY_ID))
            .where(POSTS.ID.`in`(postIds))
            .fetch { record ->
                PostForMessageSummary(
                    id = requireNotNull(record[POSTS.ID]),
                    title = requireNotNull(record[POSTS.TITLE]),
                    subtitle = record[POSTS.SUBTITLE],
                    organizationId = record[POSTS.ORGANIZATION_ID],
                    categoryPath = record[CATEGORIES.PATH],
                    thumbnailImage = record[POSTS.THUMBNAIL_IMAGE],
                    contentPreview = requireNotNull(record[contentPreview]),
                    characterCount = requireNotNull(record[characterCount]),
                    referencedAttachmentIds = requireNotNull(record[referencedAttachmentIds]).map { UUID.fromString(it) },
                )
            }
    }

    override fun findPublishedPostsByIdIn(postIds: List<UUID>): List<Post> =
        fetchPosts(fetchPostIds(POSTS.ID.`in`(postIds).and(POSTS.STATUS.eq(PostStatusEnum.PUBLISHED))))

    override fun findStaleDrafts(
        before: Instant,
        limit: Int,
        authorId: UUID?,
    ): List<Post> {
        val conditions = mutableListOf<Condition>()
        conditions += POSTS.STATUS.eq(PostStatusEnum.DRAFT)
        conditions += POSTS.UPDATED_AT_UTC.lt(before.atOffset(ZoneOffset.UTC))
        authorId?.let { conditions += POSTS.AUTHOR_ID.eq(it) }

        val staleDraftIds =
            dsl.select(POSTS.ID)
                .from(POSTS)
                .where(DSL.and(conditions))
                .orderBy(POSTS.ID)
                .limit(limit)
                .forUpdate()
                .fetch(POSTS.ID)

        return fetchPostsInOrder(staleDraftIds)
    }

    private fun findLatestPostIds(
        cursor: PostCursor?,
        size: Int,
        period: PostPeriod,
        sortType: PostSortType,
        authorId: UUID?,
        statuses: List<PostStatusEnum>?,
        categoryId: UUID?,
        visibleToUserId: UUID?,
        tagIds: List<UUID>?,
        viewerId: UUID?,
        keyword: String?,
        organizationId: UUID?,
        publishTarget: PostPublishTarget?,
    ): List<RankedPostId> {
        val sortField = temporalSortField(sortType)
        val conditions =
            baseConditions(
                authorId,
                statuses,
                categoryId,
                visibleToUserId,
                tagIds,
                viewerId,
                keyword,
                organizationId,
                publishTarget,
            ).toMutableList()
        period.days?.let {
                days ->
            conditions += POSTS.CREATED_AT_UTC.ge(Instant.now().minus(days.toLong(), ChronoUnit.DAYS).atOffset(ZoneOffset.UTC))
        }
        cursor?.let { conditions += latestCursorCondition(it, sortField) }

        return dsl.select(POSTS.ID, sortField)
            .from(POSTS)
            .where(conditions)
            .orderBy(sortField.desc(), POSTS.ID.desc())
            .limit(size)
            .fetch { record ->
                RankedPostId(
                    postId = requireNotNull(record[POSTS.ID]),
                    sortValue = requireNotNull(record[sortField]).toInstant().toEpochMilli(),
                )
            }
    }

    private fun findStatRankedPostIds(
        cursor: PostCursor?,
        size: Int,
        period: PostPeriod,
        sortType: PostSortType,
        authorId: UUID?,
        statuses: List<PostStatusEnum>?,
        categoryId: UUID?,
        visibleToUserId: UUID?,
        tagIds: List<UUID>?,
        viewerId: UUID?,
        keyword: String?,
        organizationId: UUID?,
        publishTarget: PostPublishTarget?,
    ): List<RankedPostId> {
        val sortValue = dailyStatSum(sortType)
        val conditions =
            baseConditions(
                authorId,
                statuses,
                categoryId,
                visibleToUserId,
                tagIds,
                viewerId,
                keyword,
                organizationId,
                publishTarget,
            ).toMutableList()
        period.days?.let { days -> conditions += POST_DAILY_STATS.STAT_DATE.ge(statsCutoffDate(days)) }
        val cursorCondition = cursor?.let { statsCursorCondition(it, sortValue) }

        return dsl.select(POSTS.ID, sortValue)
            .from(POSTS)
            .join(POST_DAILY_STATS).on(POST_DAILY_STATS.POST_ID.eq(POSTS.ID))
            .where(conditions)
            .groupBy(POSTS.ID, POSTS.CREATED_AT_UTC)
            .having(cursorCondition ?: DSL.trueCondition())
            .orderBy(sortValue.desc(), POSTS.CREATED_AT_UTC.desc(), POSTS.ID.desc())
            .limit(size)
            .fetch { record -> RankedPostId(requireNotNull(record[POSTS.ID]), requireNotNull(record[sortValue])) }
    }

    private fun baseConditions(
        authorId: UUID?,
        statuses: List<PostStatusEnum>?,
        categoryId: UUID?,
        visibleToUserId: UUID?,
        tagIds: List<UUID>?,
        viewerId: UUID?,
        keyword: String?,
        organizationId: UUID?,
        publishTarget: PostPublishTarget?,
    ): List<Condition> {
        val conditions = mutableListOf<Condition>()
        if (publishTarget != null) {
            conditions += visiblePublishTargetCondition(requireNotNull(authorId), publishTarget, viewerId)
        } else {
            conditions += visibilityCondition(statuses, visibleToUserId)
            authorId?.let { conditions += POSTS.AUTHOR_ID.eq(it) }
            viewerId?.let { userId ->
                conditions +=
                    DSL.notExists(
                        dsl.selectOne().from(USER_BANS)
                            .where(USER_BANS.USER_ID.eq(userId).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID))),
                    )
            }
        }
        categoryId?.let { conditions += categoryCondition(it) }
        organizationId?.let { conditions += POSTS.ORGANIZATION_ID.eq(it) }
        keyword?.let { conditions += containsIgnoreCase(POSTS.TITLE, it).or(containsIgnoreCase(POSTS.CONTENT, it)) }
        tagIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            conditions += DSL.exists(dsl.selectOne().from(POST_TAGS).where(POST_TAGS.POST_ID.eq(POSTS.ID).and(POST_TAGS.TAG_ID.`in`(ids))))
        }
        return conditions
    }

    private fun visiblePublishTargetCondition(
        userId: UUID,
        publishTarget: PostPublishTarget,
        viewerId: UUID?,
    ): Condition = publishTargetCondition(userId, publishTarget).and(visibleToViewerCondition(viewerId))

    private fun publishTargetCondition(
        userId: UUID,
        publishTarget: PostPublishTarget,
    ): Condition =
        when (publishTarget) {
            PostPublishTarget.PERSONAL -> POSTS.ORGANIZATION_ID.isNull.and(POSTS.AUTHOR_ID.eq(userId))
            PostPublishTarget.ORGANIZATION ->
                POSTS.ORGANIZATION_ID.isNotNull.and(
                    POSTS.AUTHOR_ID.eq(userId).or(isCoauthorCondition(userId)),
                )
        }

    // PostgreSQL은 OR로 묶인 IN (SELECT ...)에 posts의 색인을 쓰지 못하므로 배열로 비교한다.
    private fun isCoauthorCondition(userId: UUID): Condition {
        val coauthoredPostIds = DSL.select(POST_COAUTHORS.POST_ID).from(POST_COAUTHORS).where(POST_COAUTHORS.USER_ID.eq(userId))
        return POSTS.ID.eq(DSL.any(DSL.array(coauthoredPostIds)))
    }

    private fun categoryCondition(categoryId: UUID): Condition {
        val selected = CATEGORIES.`as`("selected")
        val descendant = CATEGORIES.`as`("descendant")
        val sameOwner = descendant.ORGANIZATION_ID.eq(selected.ORGANIZATION_ID).or(descendant.USER_ID.eq(selected.USER_ID))
        val selectedOrDescendantPath = descendant.PATH.eq(selected.PATH).or(descendant.PATH.startsWith(selected.PATH.concat("/")))

        return POSTS.CATEGORY_ID.`in`(
            dsl.select(descendant.ID)
                .from(selected)
                .join(descendant)
                .on(sameOwner.and(selectedOrDescendantPath))
                .where(selected.ID.eq(categoryId)),
        )
    }

    private fun visibilityCondition(
        statuses: List<PostStatusEnum>?,
        visibleToUserId: UUID?,
    ): Condition =
        if (visibleToUserId != null) {
            POSTS.STATUS.eq(PostStatusEnum.PUBLISHED)
                .or(POSTS.AUTHOR_ID.eq(visibleToUserId).and(POSTS.STATUS.eq(PostStatusEnum.PRIVATE)))
        } else if (statuses != null) {
            POSTS.STATUS.`in`(statuses)
        } else {
            POSTS.STATUS.eq(PostStatusEnum.PUBLISHED)
        }

    private fun latestCursorCondition(
        cursor: PostCursor,
        sortField: TableField<PostsRecord, OffsetDateTime?>,
    ): Condition {
        val cursorInstant = cursor.createdAt.atOffset(ZoneOffset.UTC)
        return sortField.lt(cursorInstant)
            .or(sortField.eq(cursorInstant).and(POSTS.ID.lt(cursor.id)))
    }

    private fun statsCursorCondition(
        cursor: PostCursor,
        sortValue: Field<Long>,
    ): Condition {
        val cursorInstant = cursor.createdAt.atOffset(ZoneOffset.UTC)
        val sameSortValue = sortValue.eq(cursor.sortValue)
        return sortValue.lt(cursor.sortValue)
            .or(sameSortValue.and(POSTS.CREATED_AT_UTC.lt(cursorInstant)))
            .or(sameSortValue.and(POSTS.CREATED_AT_UTC.eq(cursorInstant)).and(POSTS.ID.lt(cursor.id)))
    }

    private fun dailyStatSum(sortType: PostSortType): Field<Long> {
        val countField =
            when (sortType) {
                PostSortType.VIEW -> POST_DAILY_STATS.VIEW_COUNT
                PostSortType.LIKE -> POST_DAILY_STATS.LIKE_COUNT
                PostSortType.COMMENT -> POST_DAILY_STATS.COMMENT_COUNT
                PostSortType.LATEST, PostSortType.UPDATED -> throw ApiException(PostStatus.INVALID_SORT_TYPE)
            }
        return DSL.coalesce(DSL.sum(countField).cast(Long::class.java), 0L)
    }

    private fun temporalSortField(sortType: PostSortType): TableField<PostsRecord, OffsetDateTime?> =
        when (sortType) {
            PostSortType.LATEST -> POSTS.CREATED_AT_UTC
            PostSortType.UPDATED -> POSTS.UPDATED_AT_UTC
            PostSortType.VIEW, PostSortType.LIKE, PostSortType.COMMENT -> throw ApiException(PostStatus.INVALID_SORT_TYPE)
        }

    private fun fetchPosts(
        postIds: List<UUID>,
        viewerId: UUID? = null,
    ): List<Post> {
        if (postIds.isEmpty()) return emptyList()

        val detailConditions = mutableListOf<Condition>(POSTS.ID.`in`(postIds))
        viewerId?.let { userId ->
            detailConditions +=
                DSL.notExists(
                    dsl.selectOne().from(USER_BANS).where(USER_BANS.USER_ID.eq(userId).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID))),
                )
        }

        val rows =
            dsl.select(*POSTS.fields(), *USERS.fields(), *CATEGORIES.fields(), *TAGS.fields())
                .from(POSTS)
                .join(USERS).on(POSTS.AUTHOR_ID.eq(USERS.ID))
                .leftJoin(CATEGORIES).on(POSTS.CATEGORY_ID.eq(CATEGORIES.ID))
                .leftJoin(POST_TAGS).on(POST_TAGS.POST_ID.eq(POSTS.ID))
                .leftJoin(TAGS).on(POST_TAGS.TAG_ID.eq(TAGS.ID))
                .where(detailConditions)
                .fetch()

        return rows.groupBy { requireNotNull(it[POSTS.ID]) }.map { (_, postRows) -> toPost(postRows) }
    }

    private fun <T> flushThen(query: () -> T): T = query()

    private fun fetchPostIds(condition: Condition): List<UUID> =
        dsl.select(POSTS.ID).from(POSTS).where(condition).fetch(POSTS.ID).filterNotNull()

    private fun fetchPostsInOrder(postIds: List<UUID?>): List<Post> {
        val normalizedIds = postIds.filterNotNull()
        val postsById = fetchPosts(normalizedIds).associateBy { it.id!! }
        return normalizedIds.mapNotNull(postsById::get)
    }

    private fun deleteById(postId: UUID) {
        dsl.deleteFrom(POST_TAGS).where(POST_TAGS.POST_ID.eq(postId)).execute()
        dsl.deleteFrom(POSTS).where(POSTS.ID.eq(postId)).execute()
    }

    private fun toPost(rows: List<Record>): Post {
        val firstRow = rows.first()
        val postRecord = firstRow.into(POSTS)
        val author = firstRow.into(USERS).toUser()
        val category = firstRow.into(CATEGORIES).takeIf { it.id != null }?.toCategory(author)
        val tags = rows.mapNotNull { row -> row.into(TAGS).takeIf { it.id != null }?.toTag() }.toMutableSet()

        return Post(
            title = requireNotNull(postRecord.title),
            content = requireNotNull(postRecord.content),
            author = author,
            category = category,
            tags = tags,
            viewCount = requireNotNull(postRecord.viewCount),
            likeCount = requireNotNull(postRecord.likeCount),
            commentCount = requireNotNull(postRecord.commentCount),
            thumbnailImage = postRecord.thumbnailImage,
            status = requireNotNull(postRecord.status),
            organizationId = postRecord.organizationId,
            subtitle = postRecord.subtitle,
        ).apply {
            id = requireNotNull(postRecord.id)
            createdAt = requireNotNull(postRecord.createdAtUtc).toInstant()
            updatedAt = requireNotNull(postRecord.updatedAtUtc).toInstant()
        }
    }

    // 조직 글의 카테고리는 조직이 가지므로 작성자를 카테고리 소유자로 채우지 않는다.
    private fun CategoriesRecord.toCategory(author: User): Category =
        Category(
            user = author.takeIf { userId != null },
            name = requireNotNull(name),
            path = requireNotNull(path),
            depth = requireNotNull(depth),
            organizationId = organizationId,
        ).apply {
            id = requireNotNull(this@toCategory.id)
            parent = parentId?.let { parentId -> Category(user, "", "", 1, organizationId = organizationId).apply { id = parentId } }
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun TagsRecord.toTag(): Tag =
        Tag(requireNotNull(name)).apply {
            id = requireNotNull(this@toTag.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun statsCutoffDate(days: Int): LocalDate = LocalDate.now(ZoneOffset.UTC).minusDays(days.toLong())
}
