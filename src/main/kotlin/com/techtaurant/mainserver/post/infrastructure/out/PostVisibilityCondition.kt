package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import org.jooq.Condition
import org.jooq.impl.DSL
import java.util.UUID

fun visibleToViewerCondition(viewerId: UUID?): Condition {
    val publishedCondition = POSTS.STATUS.eq(PostStatusEnum.PUBLISHED)
    if (viewerId == null) {
        return publishedCondition
    }
    val ownPrivateCondition = POSTS.AUTHOR_ID.eq(viewerId).and(POSTS.STATUS.eq(PostStatusEnum.PRIVATE))
    val authorNotBannedCondition =
        DSL.notExists(
            DSL.selectOne().from(USER_BANS).where(USER_BANS.USER_ID.eq(viewerId)).and(USER_BANS.BANNED_USER_ID.eq(POSTS.AUTHOR_ID)),
        )
    return publishedCondition.or(ownPrivateCondition).and(authorNotBannedCondition)
}
