package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.jooq.tables.Organizations.Companion.ORGANIZATIONS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import org.jooq.Condition
import org.jooq.impl.DSL
import java.util.UUID

object SearchTargets {
    fun post(viewerId: UUID?): SearchTarget =
        SearchTarget(
            table = POSTS,
            idField = POSTS.ID,
            createdAtField = POSTS.CREATED_AT_UTC,
            nameFields = listOf(POSTS.TITLE),
            otherMatchCondition = { keyword -> containsIgnoreCase(POSTS.CONTENT, keyword.value) },
            visibilityCondition = postVisibilityCondition(viewerId),
        )

    fun organization(): SearchTarget =
        SearchTarget(
            table = ORGANIZATIONS,
            idField = ORGANIZATIONS.ID,
            createdAtField = ORGANIZATIONS.CREATED_AT_UTC,
            nameFields = listOf(ORGANIZATIONS.NAME),
            otherMatchCondition = { keyword -> containsIgnoreCase(ORGANIZATIONS.DESCRIPTION, keyword.value) },
            visibilityCondition = DSL.noCondition(),
        )

    private fun postVisibilityCondition(viewerId: UUID?): Condition {
        val publishedCondition = POSTS.STATUS.eq(PostStatusEnum.PUBLISHED)
        if (viewerId == null) {
            return publishedCondition
        }
        return publishedCondition.andNotExists(
            DSL.selectOne().from(USER_BANS).where(USER_BANS.USER_ID.eq(viewerId)).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID)),
        )
    }
}
