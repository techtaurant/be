package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.LinkTags.Companion.LINK_TAGS
import com.techtaurant.mainserver.jooq.tables.PostTags.Companion.POST_TAGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.post.infrastructure.out.visibleToViewerCondition
import org.jooq.Condition
import org.jooq.impl.DSL

object RoomConditions {
    fun visibleRoom(): Condition = hasMember().or(hasPublishedPost()).or(hasLink())

    private fun hasMember(): Condition =
        DSL.exists(
            DSL.selectOne()
                .from(ROOM_MEMBERS)
                .where(ROOM_MEMBERS.TAG_ID.eq(TAGS.ID))
                .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull),
        )

    private fun hasPublishedPost(): Condition =
        DSL.exists(
            DSL.selectOne()
                .from(POST_TAGS)
                .join(POSTS)
                .on(POSTS.ID.eq(POST_TAGS.POST_ID))
                .where(POST_TAGS.TAG_ID.eq(TAGS.ID))
                .and(visibleToViewerCondition(viewerId = null)),
        )

    private fun hasLink(): Condition = DSL.exists(DSL.selectOne().from(LINK_TAGS).where(LINK_TAGS.TAG_ID.eq(TAGS.ID)))
}
