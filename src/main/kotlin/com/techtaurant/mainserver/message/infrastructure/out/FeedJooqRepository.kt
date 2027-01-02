package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.OrganizationFollows.Companion.ORGANIZATION_FOLLOWS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.UserFollows.Companion.USER_FOLLOWS
import com.techtaurant.mainserver.message.dto.FeedCursor
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.conf.SettingsTools
import org.jooq.conf.StatementType
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@Repository
class FeedJooqRepository(
    private val dsl: DSLContext,
) : FeedRepository {
    override fun findMessageCursors(
        viewerId: UUID?,
        kinds: List<MessageKind>?,
        sort: FeedSortType,
        period: FeedPeriod,
        cursor: FeedCursor?,
        limit: Int,
        followerId: UUID?,
    ): List<FeedCursor> {
        val countField = countFieldOf(sort)
        val messages =
            MessageConditions.visibleRootMessage(viewerId, shouldCheckBanPerMessage = countField != null && followerId == null)
                .and(isKindIn(kinds))
                .and(isCreatedWithin(period))
                .and(isAfter(cursor, countField))
        if (followerId == null) {
            return findMessageCursors(messages, sort, limit)
        }
        if (!hasFollows(followerId)) {
            return emptyList()
        }
        val followedMessages = messages.and(isFollowedBy(followerId))
        val recentSince = if (sort == FeedSortType.LATEST && kinds.isNullOrEmpty()) findRecentSince(period, cursor, limit) else null
        if (recentSince == null) {
            return findMessageCursors(followedMessages, sort, limit)
        }
        val recentCursors = findMessageCursors(followedMessages.and(MESSAGES.CREATED_AT_UTC.ge(recentSince)), sort, limit)
        return if (recentCursors.size == limit) recentCursors else findLatestCursorsByFollow(messages, followerId, limit)
    }

    private fun findMessageCursors(
        condition: Condition,
        sort: FeedSortType,
        limit: Int,
    ): List<FeedCursor> {
        val countField = countFieldOf(sort)
        val orderFields = listOfNotNull(countField, MESSAGES.CREATED_AT_UTC, MESSAGES.ID)
        return dsl.select(orderFields)
            .from(MESSAGES)
            .where(condition)
            .orderBy(orderFields.map { it.desc() })
            .limit(limit)
            .fetch {
                FeedCursor(
                    sortType = sort,
                    sortValue = countField?.let { field -> it[field]!! } ?: 0,
                    createdAt = it[MESSAGES.CREATED_AT_UTC]!!.toInstant(),
                    id = it[MESSAGES.ID]!!,
                )
            }
    }

    private fun hasFollows(followerId: UUID): Boolean =
        dsl.fetchExists(USER_FOLLOWS, USER_FOLLOWS.FOLLOWER_ID.eq(followerId)) ||
            dsl.fetchExists(ORGANIZATION_FOLLOWS, ORGANIZATION_FOLLOWS.USER_ID.eq(followerId))

    /** 먼저 살펴볼 최근 메시지가 시작하는 시각. 남은 메시지가 그보다 적으면 null이다. */
    private fun findRecentSince(
        period: FeedPeriod,
        cursor: FeedCursor?,
        limit: Int,
    ): OffsetDateTime? =
        dsl.select(MESSAGES.CREATED_AT_UTC)
            .from(MESSAGES)
            .where(MESSAGES.PARENT_MESSAGE_ID.isNull)
            .and(MESSAGES.DELETED_AT_UTC.isNull)
            .and(isCreatedWithin(period))
            .and(isAfter(cursor, countField = null))
            .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
            .offset(limit * RECENT_MESSAGES_PER_ROW - 1)
            .limit(1)
            .fetchOne(MESSAGES.CREATED_AT_UTC)

    /** 팔로우한 사람마다 최신 메시지를 [limit]개까지 찾고 팔로우한 조직의 글과 합친다. 팔로우가 많고 최근 글이 있으면 [isFollowedBy]보다 느리다. */
    private fun findLatestCursorsByFollow(
        messages: Condition,
        followerId: UUID,
        limit: Int,
    ): List<FeedCursor> {
        // 팔로우가 많으면 PostgreSQL이 비용을 크게 잡아 읽는 시간의 열 배를 JIT 컴파일에 쓴다.
        dsl.setLocal(DSL.name("jit"), DSL.inline("off")).execute()

        val userMessages =
            DSL.lateral(
                DSL.select(MESSAGES.CREATED_AT_UTC, MESSAGES.ID)
                    .from(MESSAGES)
                    .where(messages)
                    .and(MESSAGES.AUTHOR_ID.eq(USER_FOLLOWS.FOLLOWING_ID))
                    .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
                    .limit(limit),
            ).`as`("user_messages")
        val organizationPosts =
            DSL.select(MESSAGES.CREATED_AT_UTC, MESSAGES.ID)
                .from(MESSAGES)
                .join(POSTS).on(POSTS.ID.eq(MESSAGES.POST_ID))
                .join(ORGANIZATION_FOLLOWS).on(ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(POSTS.ORGANIZATION_ID))
                .where(messages)
                .and(MESSAGES.KIND.eq(MessageKind.POST))
                .and(ORGANIZATION_FOLLOWS.USER_ID.eq(followerId))
                .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
                .limit(limit)
        val followedMessages =
            DSL.select(userMessages.field(MESSAGES.CREATED_AT_UTC), userMessages.field(MESSAGES.ID))
                .from(USER_FOLLOWS)
                .crossJoin(userMessages)
                .where(USER_FOLLOWS.FOLLOWER_ID.eq(followerId))
                .union(organizationPosts)
                .asTable("followed_messages")
        val createdAt = followedMessages.field(MESSAGES.CREATED_AT_UTC)!!
        val id = followedMessages.field(MESSAGES.ID)!!
        // 값을 바인딩하면 PostgreSQL이 값을 보지 않고 세운 계획을 다시 써서 글마다 차단 목록을 모두 읽는다.
        val inlinedValues = SettingsTools.clone(dsl.settings()).withStatementType(StatementType.STATIC_STATEMENT)
        return DSL.using(dsl.configuration().derive(inlinedValues))
            .select(createdAt, id)
            .from(followedMessages)
            .orderBy(createdAt.desc(), id.desc())
            .limit(limit)
            .fetch { FeedCursor(FeedSortType.LATEST, sortValue = 0, createdAt = it[createdAt]!!.toInstant(), id = it[id]!!) }
    }

    /** 최신순은 수를 보지 않아 null이다. */
    private fun countFieldOf(sort: FeedSortType): Field<Long?>? =
        when (sort) {
            FeedSortType.LATEST -> null
            FeedSortType.VIEW -> MESSAGES.VIEW_COUNT
            FeedSortType.LIKE -> MESSAGES.LIKE_COUNT
            FeedSortType.COMMENT -> MESSAGES.REPLY_COUNT
        }

    private fun isKindIn(kinds: List<MessageKind>?): Condition {
        if (kinds.isNullOrEmpty()) {
            return DSL.noCondition()
        }
        return MESSAGES.KIND.`in`(kinds)
    }

    private fun isCreatedWithin(period: FeedPeriod): Condition {
        val days = period.days ?: return DSL.noCondition()
        return MESSAGES.CREATED_AT_UTC.ge(Instant.now().minus(days, ChronoUnit.DAYS).atOffset(ZoneOffset.UTC))
    }

    private fun isFollowedBy(followerId: UUID): Condition {
        val followsAuthor =
            DSL.exists(
                DSL.selectOne()
                    .from(USER_FOLLOWS)
                    .where(USER_FOLLOWS.FOLLOWER_ID.eq(followerId))
                    .and(USER_FOLLOWS.FOLLOWING_ID.eq(MESSAGES.AUTHOR_ID)),
            )
        val followsPostOrganization =
            DSL.exists(
                DSL.selectOne()
                    .from(POSTS)
                    .join(ORGANIZATION_FOLLOWS).on(ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(POSTS.ORGANIZATION_ID))
                    .where(POSTS.ID.eq(MESSAGES.POST_ID))
                    .and(ORGANIZATION_FOLLOWS.USER_ID.eq(followerId)),
            )
        return followsAuthor.or(MESSAGES.KIND.eq(MessageKind.POST).and(followsPostOrganization))
    }

    private fun isAfter(
        cursor: FeedCursor?,
        countField: Field<Long?>?,
    ): Condition {
        if (cursor == null) {
            return DSL.noCondition()
        }
        val createdAt = cursor.createdAt.atOffset(ZoneOffset.UTC)
        if (countField == null) {
            return DSL.row(MESSAGES.CREATED_AT_UTC, MESSAGES.ID).lt(createdAt, cursor.id)
        }
        return DSL.row(countField, MESSAGES.CREATED_AT_UTC, MESSAGES.ID).lt(cursor.sortValue, createdAt, cursor.id)
    }

    companion object {
        /** 결과 한 행을 얻으려고 살펴볼 최근 메시지 수. 작으면 차단이 많을 때, 크면 오래된 글만 있을 때 느려진다. */
        private const val RECENT_MESSAGES_PER_ROW = 200
    }
}
