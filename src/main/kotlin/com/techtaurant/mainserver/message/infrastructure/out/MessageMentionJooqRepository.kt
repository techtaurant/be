package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageMentions.Companion.MESSAGE_MENTIONS
import com.techtaurant.mainserver.message.dto.MessageMentionResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.user.entity.User
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class MessageMentionJooqRepository(
    private val dsl: DSLContext,
) : MessageMentionRepository {
    override fun insertIfAbsent(
        message: Message,
        mentionedUsers: List<User>,
    ) {
        if (mentionedUsers.isEmpty()) {
            return
        }
        val createdAtUtc = message.createdAt.atOffset(ZoneOffset.UTC)
        dsl.insertInto(
            MESSAGE_MENTIONS,
            MESSAGE_MENTIONS.MESSAGE_ID,
            MESSAGE_MENTIONS.MENTIONED_USER_ID,
            MESSAGE_MENTIONS.MENTIONED_HANDLE,
            MESSAGE_MENTIONS.CREATED_AT_UTC,
        )
            .valuesOfRows(mentionedUsers.map { DSL.row(message.id, it.id, it.handle, createdAtUtc) })
            .onConflict(MESSAGE_MENTIONS.MESSAGE_ID, MESSAGE_MENTIONS.MENTIONED_USER_ID)
            .doNothing()
            .execute()
    }

    override fun findByMessageIds(messageIds: Collection<UUID>): Map<UUID, List<MessageMentionResponse>> {
        if (messageIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(MESSAGE_MENTIONS.MESSAGE_ID, MESSAGE_MENTIONS.MENTIONED_USER_ID, MESSAGE_MENTIONS.MENTIONED_HANDLE)
            .from(MESSAGE_MENTIONS)
            .where(MESSAGE_MENTIONS.MESSAGE_ID.`in`(messageIds))
            .orderBy(MESSAGE_MENTIONS.MESSAGE_ID, MESSAGE_MENTIONS.MENTIONED_HANDLE)
            .fetch()
            .groupBy({ it.value1()!! }, { MessageMentionResponse(userId = it.value2()!!, handle = it.value3()!!) })
    }
}
