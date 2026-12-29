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
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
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
        val orderFields = listOfNotNull(countField, MESSAGES.CREATED_AT_UTC, MESSAGES.ID)
        return dsl.select(orderFields)
            .from(MESSAGES)
            .where(MessageConditions.visibleRootMessage(viewerId))
            .and(isKindIn(kinds))
            .and(isCreatedWithin(period))
            .and(isAfter(cursor, countField))
            .and(isFollowedBy(followerId))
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

    private fun isFollowedBy(followerId: UUID?): Condition {
        if (followerId == null) {
            return DSL.noCondition()
        }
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
}
