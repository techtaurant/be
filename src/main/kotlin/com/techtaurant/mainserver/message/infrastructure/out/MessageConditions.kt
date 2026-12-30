package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.Messages
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.post.infrastructure.out.visibleToViewerCondition
import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL
import java.util.UUID

/** 메시지를 보이는 목록이 함께 쓰는 조건. 부분 색인을 쓰려면 parent_message_id와 deleted_at_utc의 IS NULL이 그대로 있어야 한다. */
object MessageConditions {
    /** 대화째 볼 수 있는 맨 위 메시지. 공개하지 않은 글의 대화는 글을 쓴 사람에게도 보이지 않는다. */
    fun visibleRootMessage(
        viewerId: UUID?,
        messages: Messages = MESSAGES,
        shouldCheckBanPerMessage: Boolean = false,
    ): Condition = isRootShownTo(viewerId?.let { DSL.value(it) }, messages, shouldCheckBanPerMessage)

    /** 여러 사람의 것을 한 번에 셀 때는 [viewerId]에 보는 사람의 ID 열을 넘긴다. */
    fun visibleRootMessage(viewerId: Field<UUID?>): Condition = isRootShownTo(viewerId, MESSAGES)

    private fun isRootShownTo(
        viewerId: Field<UUID?>?,
        messages: Messages,
        shouldCheckBanPerMessage: Boolean = false,
    ): Condition =
        messages.PARENT_MESSAGE_ID.isNull
            .and(isShownTo(viewerId, messages, shouldCheckBanPerMessage))
            .and(messages.POST_ID.isNull.or(belongsToVisiblePost(viewerId, messages)))

    /** 그 행을 지우지 않았고 차단한 사람이 쓰지 않았는지만 본다. 종류와 맨 위 메시지는 확인하지 않는다. */
    fun visibleReply(
        viewerId: UUID?,
        messages: Messages = MESSAGES,
    ): Condition = isShownTo(viewerId?.let { DSL.value(it) }, messages)

    /** 대화는 지운 답글 아래의 답글도 보이지 않는다. [visibleReply]는 그 행만 보므로 답글 하나를 고를 때는 함께 건다. */
    fun hasNoDeletedAncestor(replies: Messages = MESSAGES): Condition {
        val ancestors = DSL.name("ancestors")
        val parents = MESSAGES.`as`("parents")
        val ancestorParentId = DSL.field(ancestors.append("parent_message_id"), MESSAGES.PARENT_MESSAGE_ID.dataType)
        val ancestorDeletedAt = DSL.field(ancestors.append("deleted_at_utc"), MESSAGES.DELETED_AT_UTC.dataType)
        val ancestorsQuery =
            ancestors.fields("parent_message_id", "deleted_at_utc").`as`(
                DSL.select(parents.PARENT_MESSAGE_ID, parents.DELETED_AT_UTC)
                    .from(parents)
                    .where(parents.ID.eq(replies.PARENT_MESSAGE_ID))
                    .unionAll(
                        DSL.select(parents.PARENT_MESSAGE_ID, parents.DELETED_AT_UTC)
                            .from(parents)
                            .join(DSL.table(ancestors)).on(parents.ID.eq(ancestorParentId)),
                    ),
            )
        return DSL.notExists(DSL.withRecursive(ancestorsQuery).selectOne().from(ancestorsQuery).where(ancestorDeletedAt.isNotNull))
    }

    private fun isShownTo(
        viewerId: Field<UUID?>?,
        messages: Messages,
        shouldCheckBanPerMessage: Boolean = false,
    ): Condition = messages.DELETED_AT_UTC.isNull.and(isNotBannedBy(viewerId, messages.AUTHOR_ID, shouldCheckBanPerMessage))

    // visibleToViewerCondition은 보는 사람을 넘기면 내 비공개 글도 남긴다. 그래서 공개한 글만 고르는 데 쓰고 차단은 따로 본다.
    private fun belongsToVisiblePost(
        viewerId: Field<UUID?>?,
        messages: Messages,
    ): Condition =
        DSL.exists(
            DSL.selectOne()
                .from(POSTS)
                .where(POSTS.ID.eq(messages.POST_ID))
                .and(visibleToViewerCondition(viewerId = null))
                .and(isNotBannedBy(viewerId, POSTS.AUTHOR_ID))
                // 없으면 PostgreSQL이 한 쪽을 읽을 때마다 글 표를 통째로 읽는다.
                .offset(0),
        )

    private fun isNotBannedBy(
        viewerId: Field<UUID?>?,
        authorId: Field<UUID?>,
        shouldCheckBanPerMessage: Boolean = false,
    ): Condition {
        if (viewerId == null) {
            return DSL.noCondition()
        }
        val bans = DSL.selectOne().from(USER_BANS).where(USER_BANS.USER_ID.eq(viewerId)).and(USER_BANS.BANNED_USER_ID.eq(authorId))
        // offset(0)이 없으면 PostgreSQL이 동점 구간의 남은 행을 거의 없다고 보고, 차단을 조인한 뒤 전부 정렬한다.
        return DSL.notExists(if (shouldCheckBanPerMessage) bans.offset(0) else bans)
    }
}
