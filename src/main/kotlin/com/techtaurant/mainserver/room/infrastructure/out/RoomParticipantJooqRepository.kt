package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageRooms.Companion.MESSAGE_ROOMS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.message.infrastructure.out.MessageConditions
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class RoomParticipantJooqRepository(
    private val dsl: DSLContext,
) : RoomParticipantRepository {
    override fun findRecentParticipantIds(
        roomId: UUID,
        viewerId: UUID?,
        limit: Int,
    ): List<UUID> {
        val root = MESSAGES.`as`("root")
        val reply = MESSAGES.`as`("reply")
        val visibleReplies =
            DSL.select(reply.AUTHOR_ID, reply.CREATED_AT_UTC)
                .from(reply)
                .where(reply.ROOT_MESSAGE_ID.eq(root.ID))
                .and(MessageConditions.visibleReply(viewerId, reply))
        // 답글을 대화마다 읽지 않고 조인하면 PostgreSQL이 다른 방의 메시지까지 통째로 읽는다.
        val threadMessages =
            DSL.lateral(DSL.select(root.AUTHOR_ID, root.CREATED_AT_UTC).unionAll(visibleReplies)).`as`("thread_messages")
        val authorId = threadMessages.field(root.AUTHOR_ID)!!
        val lastMessageAt = DSL.max(threadMessages.field(root.CREATED_AT_UTC))

        return dsl.select(authorId)
            .from(MESSAGE_ROOMS)
            .join(root).on(root.ID.eq(MESSAGE_ROOMS.MESSAGE_ID))
            .crossJoin(threadMessages)
            .where(MESSAGE_ROOMS.TAG_ID.eq(roomId))
            .and(MessageConditions.visibleRootMessage(viewerId, root))
            .groupBy(authorId)
            .orderBy(lastMessageAt.desc(), authorId)
            .limit(limit)
            .fetch { it.value1()!! }
    }
}
