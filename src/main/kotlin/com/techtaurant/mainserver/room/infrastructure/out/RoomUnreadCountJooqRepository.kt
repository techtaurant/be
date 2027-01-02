package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class RoomUnreadCountJooqRepository(
    private val dsl: DSLContext,
) : RoomUnreadCountRepository {
    override fun countUnreadMessagesByRoomId(userId: UUID): Map<UUID, Int> =
        fetchUnreadCounts(viewerId = DSL.value(userId), members = ROOM_MEMBERS.USER_ID.eq(userId))
            .associate { it.roomId to it.unreadCount }

    override fun countUnreadMessages(
        roomIds: Collection<UUID>,
        userIds: Collection<UUID>,
    ): List<RoomUnreadCount> =
        fetchUnreadCounts(
            viewerId = ROOM_MEMBERS.USER_ID,
            // 사용자를 IN 목록으로 넘기면 접속한 사람 수마다 다른 SQL이 되어 PostgreSQL이 매번 계획을 새로 세운다.
            members = ROOM_MEMBERS.TAG_ID.`in`(roomIds).and(ROOM_MEMBERS.USER_ID.eq(DSL.any(*userIds.toTypedArray()))),
        )

    private fun fetchUnreadCounts(
        viewerId: Field<UUID?>,
        members: Condition,
    ): List<RoomUnreadCount> {
        val unreadMessages =
            DSL.selectOne()
                .from(MESSAGE_ROOMS)
                .join(MESSAGES).on(MESSAGES.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
                .where(MESSAGE_ROOMS.TAG_ID.eq(ROOM_MEMBERS.TAG_ID))
                .and(unreadRootMessage(viewerId))
                .limit(MAX_UNREAD_COUNT)
                .asTable("unread_messages")
        val unreadCount = DSL.count().`as`("unread_count")
        val unread = DSL.lateral(DSL.select(unreadCount).from(unreadMessages)).`as`("unread")

        return dsl.select(ROOM_MEMBERS.TAG_ID, ROOM_MEMBERS.USER_ID, unread.field(unreadCount))
            .from(ROOM_MEMBERS)
            .crossJoin(unread)
            .where(members)
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .and(ROOM_MEMBERS.IS_MUTED.eq(false))
            .fetch { RoomUnreadCount(requireNotNull(it.value1()), requireNotNull(it.value2()), requireNotNull(it.value3())) }
    }

    private fun unreadRootMessage(viewerId: Field<UUID?>): Condition =
        MESSAGE_ROOMS.CREATED_AT_UTC.gt(ROOM_MEMBERS.LAST_READ_AT_UTC)
            .and(MESSAGES.AUTHOR_ID.ne(viewerId))
            .and(MessageConditions.visibleRootMessage(viewerId))

    private companion object {
        const val MAX_UNREAD_COUNT = 100
    }
}
