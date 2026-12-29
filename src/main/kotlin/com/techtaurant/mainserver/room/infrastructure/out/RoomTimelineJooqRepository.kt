package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class RoomTimelineJooqRepository(
    private val dsl: DSLContext,
) : RoomTimelineRepository {
    override fun findRootMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition> {
        val readsNext = cursor?.direction == MessageTimelineDirection.NEXT
        val order =
            listOf(MESSAGE_ROOMS.CREATED_AT_UTC, MESSAGE_ROOMS.MESSAGE_ID).map { if (readsNext) it.asc() else it.desc() }
        return dsl.select(MESSAGE_ROOMS.MESSAGE_ID, MESSAGE_ROOMS.CREATED_AT_UTC)
            .from(MESSAGE_ROOMS)
            .join(MESSAGES)
            .on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
            .where(MESSAGE_ROOMS.TAG_ID.eq(roomId))
            .and(cursor?.let { beyondCursor(it) } ?: DSL.noCondition())
            .and(MessageConditions.visibleRootMessage(viewerId))
            .and(if (kinds.isEmpty()) DSL.noCondition() else MESSAGES.KIND.`in`(kinds))
            .orderBy(order)
            .limit(limit)
            .fetch { MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()) }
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

    private fun beyondCursor(cursor: MessageTimelineCursor): Condition {
        val position = DSL.row(MESSAGE_ROOMS.CREATED_AT_UTC, MESSAGE_ROOMS.MESSAGE_ID)
        val cursorPosition = DSL.row(cursor.createdAt.atOffset(ZoneOffset.UTC), cursor.messageId)
        return when (cursor.direction) {
            MessageTimelineDirection.PREVIOUS -> if (cursor.includesMessage) position.le(cursorPosition) else position.lt(cursorPosition)
            MessageTimelineDirection.NEXT -> if (cursor.includesMessage) position.ge(cursorPosition) else position.gt(cursorPosition)
        }
    }
}
