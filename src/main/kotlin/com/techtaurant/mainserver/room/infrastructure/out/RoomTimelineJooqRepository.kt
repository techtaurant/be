package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.Links.Companion.LINKS
import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.RoomReplyNotices.Companion.ROOM_REPLY_NOTICES
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class RoomTimelineJooqRepository(
    private val dsl: DSLContext,
) : RoomTimelineRepository {
    override fun findRecentPublicMessages(
        roomIds: List<UUID>,
        limitPerRoom: Int,
    ): Map<UUID, List<RecentRoomMessage>> {
        if (roomIds.isEmpty()) return emptyMap()

        val preview = DSL.left(MESSAGES.CONTENT, 200).`as`("preview")
        val postedAt = MESSAGE_ROOMS.CREATED_AT_UTC.`as`("posted_at")
        val recent =
            DSL.lateral(
                DSL.select(
                    MESSAGES.ID,
                    MESSAGES.KIND,
                    MESSAGES.AUTHOR_ID,
                    MESSAGES.POST_ID,
                    MESSAGES.LINK_ID,
                    MESSAGES.CREATED_AT_UTC,
                    preview,
                    postedAt,
                )
                    .from(MESSAGE_ROOMS)
                    .join(MESSAGES).on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
                    .where(MESSAGE_ROOMS.TAG_ID.eq(TAGS.ID))
                    .and(MessageConditions.visibleRootMessage(viewerId = null))
                    .orderBy(MESSAGE_ROOMS.CREATED_AT_UTC.desc(), MESSAGE_ROOMS.MESSAGE_ID.desc())
                    .limit(limitPerRoom),
            ).`as`("recent")

        val id = recent.field(MESSAGES.ID)!!
        val kind = recent.field(MESSAGES.KIND)!!
        val createdAt = recent.field(MESSAGES.CREATED_AT_UTC)!!
        val content = recent.field(preview)!!
        return dsl.select(TAGS.ID, id, kind, createdAt, content, USERS.NAME, POSTS.TITLE, LINKS.TITLE)
            .from(TAGS)
            .crossJoin(recent)
            .join(USERS).on(USERS.ID.eq(recent.field(MESSAGES.AUTHOR_ID)))
            .leftJoin(POSTS).on(POSTS.ID.eq(recent.field(MESSAGES.POST_ID)))
            .leftJoin(LINKS).on(LINKS.ID.eq(recent.field(MESSAGES.LINK_ID)))
            .where(TAGS.ID.`in`(roomIds))
            .orderBy(TAGS.ID, recent.field(postedAt)!!.desc(), id.desc())
            .fetch { row ->
                val messageKind = requireNotNull(row[kind])
                RecentRoomMessage(
                    roomId = requireNotNull(row[TAGS.ID]),
                    id = requireNotNull(row[id]),
                    kind = messageKind,
                    authorName = requireNotNull(row[USERS.NAME]),
                    summary =
                        if (messageKind == MessageKind.POST) {
                            requireNotNull(row[POSTS.TITLE])
                        } else {
                            row[content].orEmpty().ifEmpty { row[LINKS.TITLE].orEmpty() }
                        },
                    createdAt = requireNotNull(row[createdAt]).toInstant(),
                )
            }.groupBy { it.roomId }
    }

    override fun findRootMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition> {
        return dsl.select(MESSAGE_ROOMS.MESSAGE_ID, MESSAGE_ROOMS.CREATED_AT_UTC)
            .from(MESSAGE_ROOMS)
            .join(MESSAGES)
            .on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
            .where(MESSAGE_ROOMS.TAG_ID.eq(roomId))
            .and(cursor?.let { beyondCursor(it, MESSAGE_ROOMS.CREATED_AT_UTC, MESSAGE_ROOMS.MESSAGE_ID) } ?: DSL.noCondition())
            .and(MessageConditions.visibleRootMessage(viewerId))
            .and(if (kinds.isEmpty()) DSL.noCondition() else MESSAGES.KIND.`in`(kinds))
            .orderBy(nearestFirst(cursor, MESSAGE_ROOMS.CREATED_AT_UTC, MESSAGE_ROOMS.MESSAGE_ID))
            .limit(limit)
            .fetch { MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()) }
    }

    override fun findReplyNotices(
        roomId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<RoomReplyNoticePosition> {
        val rootMessages = MESSAGES.`as`("root_messages")
        val createdAt = ROOM_REPLY_NOTICES.CREATED_AT_UTC
        val replyId = ROOM_REPLY_NOTICES.REPLY_MESSAGE_ID
        return dsl.select(replyId, createdAt, MESSAGES.ROOT_MESSAGE_ID)
            .from(ROOM_REPLY_NOTICES)
            .join(MESSAGES)
            .on(MESSAGES.ID.eq(replyId))
            .join(rootMessages)
            .on(rootMessages.ID.eq(MESSAGES.ROOT_MESSAGE_ID))
            .where(ROOM_REPLY_NOTICES.TAG_ID.eq(roomId))
            .and(cursor?.let { beyondCursor(it, createdAt, replyId) } ?: DSL.noCondition())
            .and(MessageConditions.visibleReply(viewerId))
            .and(MessageConditions.hasNoDeletedAncestor())
            .and(MessageConditions.visibleRootMessage(viewerId, rootMessages, shouldCheckBanPerMessage = true))
            .orderBy(nearestFirst(cursor, createdAt, replyId))
            .limit(limit)
            .fetch { RoomReplyNoticePosition(MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()), it.value3()!!) }
    }

    override fun findRootMessage(
        roomId: UUID,
        viewerId: UUID?,
        rootMessageId: UUID,
    ): MessageTimelinePosition? =
        dsl.select(MESSAGE_ROOMS.MESSAGE_ID, MESSAGE_ROOMS.CREATED_AT_UTC)
            .from(MESSAGE_ROOMS)
            .join(MESSAGES)
            .on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
            .where(MESSAGE_ROOMS.TAG_ID.eq(roomId))
            .and(MESSAGE_ROOMS.MESSAGE_ID.eq(rootMessageId))
            .and(MessageConditions.visibleRootMessage(viewerId))
            .fetchOne { MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()) }

    private fun nearestFirst(
        cursor: MessageTimelineCursor?,
        createdAt: Field<OffsetDateTime?>,
        messageId: Field<UUID?>,
    ) = listOf(createdAt, messageId).map { if (cursor?.direction == MessageTimelineDirection.NEXT) it.asc() else it.desc() }

    private fun beyondCursor(
        cursor: MessageTimelineCursor,
        createdAt: Field<OffsetDateTime?>,
        messageId: Field<UUID?>,
    ): Condition {
        val position = DSL.row(createdAt, messageId)
        val cursorPosition = DSL.row(cursor.createdAt.atOffset(ZoneOffset.UTC), cursor.messageId)
        return when (cursor.direction) {
            MessageTimelineDirection.PREVIOUS -> if (cursor.includesMessage) position.le(cursorPosition) else position.lt(cursorPosition)
            MessageTimelineDirection.NEXT -> if (cursor.includesMessage) position.ge(cursorPosition) else position.gt(cursorPosition)
        }
    }
}
