package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class RoomUnreadCountJooqRepository(
    private val dsl: DSLContext,
) : RoomUnreadCountRepository {
    override fun countUnreadMessagesByRoomId(userId: UUID): Map<UUID, Int> {
        val unreadMessages =
            DSL.selectOne()
                .from(MESSAGE_ROOMS)
                .join(MESSAGES).on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
                .where(MESSAGE_ROOMS.TAG_ID.eq(ROOM_MEMBERS.TAG_ID))
                .and(unreadRootMessage(userId))
                .limit(MAX_UNREAD_COUNT)
                .asTable("unread_messages")
        val unreadCount = DSL.count().`as`("unread_count")
        val unread = DSL.lateral(DSL.select(unreadCount).from(unreadMessages)).`as`("unread")

        return dsl.select(ROOM_MEMBERS.TAG_ID, unread.field(unreadCount))
            .from(ROOM_MEMBERS)
            .crossJoin(unread)
            .where(ROOM_MEMBERS.USER_ID.eq(userId))
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .and(ROOM_MEMBERS.IS_MUTED.eq(false))
            .fetch()
            .associate { requireNotNull(it.value1()) to requireNotNull(it.value2()) }
    }

    private fun unreadRootMessage(userId: UUID): Condition =
        MESSAGE_ROOMS.CREATED_AT_UTC.gt(ROOM_MEMBERS.LAST_READ_AT_UTC)
            .and(MESSAGES.AUTHOR_ID.ne(userId))
            .and(MessageConditions.visibleRootMessage(userId))

    private companion object {
        const val MAX_UNREAD_COUNT = 100
    }
}
