package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.Links.Companion.LINKS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.Organizations.Companion.ORGANIZATIONS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.room.infrastructure.out.RoomConditions
import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL
import java.util.UUID

object SearchTargets {
    fun post(viewerId: UUID?): SearchTarget =
        SearchTarget(
            table = POSTS,
            idField = POSTS.ID,
            createdAtField = POSTS.CREATED_AT_UTC,
            nameFields = listOf(POSTS.TITLE),
            otherMatchCondition = { dsl, keyword ->
                val categoryIds =
                    dsl.select(CATEGORIES.ID)
                        .from(CATEGORIES)
                        .where(containsIgnoreCase(CATEGORIES.PATH, keyword.value))
                        .fetch(CATEGORIES.ID)

                containsIgnoreCase(POSTS.CONTENT, keyword.value)
                    .or(containsIgnoreCase(POSTS.SUBTITLE, keyword.value))
                    .or(POSTS.CATEGORY_ID.`in`(categoryIds))
            },
            visibilityCondition = postVisibilityCondition(viewerId),
        )

    fun message(viewerId: UUID?): SearchTarget =
        SearchTarget(
            table = MESSAGES,
            idField = MESSAGES.ID,
            createdAtField = MESSAGES.CREATED_AT_UTC,
            nameFields = emptyList(),
            otherMatchCondition = { dsl, keyword ->
                val hit = MESSAGES.`as`("hit")
                val rootIds =
                    dsl.select(DSL.coalesce(hit.ROOT_MESSAGE_ID, hit.ID))
                        .from(hit)
                        .where(containsIgnoreCase(hit.SEARCH_TEXT, keyword.value))
                        .and(MessageConditions.visibleReply(viewerId, hit))
                MESSAGES.ID.`in`(rootIds)
            },
            visibilityCondition = MessageConditions.visibleRootMessage(viewerId),
        )

    fun link(): SearchTarget =
        SearchTarget(
            table = LINKS,
            idField = LINKS.ID,
            createdAtField = LINKS.CREATED_AT_UTC,
            nameFields = listOf(LINKS.TITLE),
            otherMatchCondition = { _, keyword ->
                val urlWithoutScheme =
                    DSL.field(
                        "substring({0} from {1})",
                        LINKS.CANONICAL_URL.dataType,
                        LINKS.CANONICAL_URL,
                        DSL.inline(9),
                    )
                containsIgnoreCase(urlWithoutScheme, keyword.value).or(containsIgnoreCase(LINKS.SUMMARY, keyword.value))
            },
            visibilityCondition = DSL.noCondition(),
        )

    fun room(): SearchTarget =
        SearchTarget(
            table = TAGS,
            idField = TAGS.ID,
            createdAtField = TAGS.CREATED_AT_UTC,
            nameFields = listOf(TAGS.NAME),
            otherMatchCondition = { _, keyword -> containsIgnoreCase(TAGS.DESCRIPTION, keyword.value) },
            visibilityCondition = RoomConditions.visibleRoom(),
        )

    fun organization(): SearchTarget =
        SearchTarget(
            table = ORGANIZATIONS,
            idField = ORGANIZATIONS.ID,
            createdAtField = ORGANIZATIONS.CREATED_AT_UTC,
            nameFields = listOf(ORGANIZATIONS.NAME),
            otherMatchCondition = { _, keyword -> containsIgnoreCase(ORGANIZATIONS.DESCRIPTION, keyword.value) },
            visibilityCondition = DSL.noCondition(),
        )

    fun user(viewerId: UUID?): SearchTarget =
        SearchTarget(
            table = USERS,
            idField = USERS.ID,
            createdAtField = USERS.CREATED_AT_UTC,
            nameFields = listOf(USERS.NAME, USERS.HANDLE),
            otherMatchCondition = { _, keyword -> containsIgnoreCase(USERS.BIO, keyword.value) },
            visibilityCondition = notBannedCondition(viewerId, USERS.ID),
        )

    private fun postVisibilityCondition(viewerId: UUID?): Condition =
        POSTS.STATUS.eq(DSL.inline(PostStatusEnum.PUBLISHED, POSTS.STATUS.dataType))
            .and(notBannedCondition(viewerId, POSTS.AUTHOR_ID))

    private fun notBannedCondition(
        viewerId: UUID?,
        userIdField: Field<UUID?>,
    ): Condition {
        if (viewerId == null) {
            return DSL.noCondition()
        }
        return DSL.notExists(
            DSL.selectOne().from(USER_BANS).where(USER_BANS.USER_ID.eq(viewerId)).and(USER_BANS.BANNED_USER_ID.eq(userIdField)),
        )
    }
}
