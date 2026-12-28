package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageLikeLog.Companion.MESSAGE_LIKE_LOG
import com.techtaurant.mainserver.jooq.tables.records.MessageLikeLogRecord
import com.techtaurant.mainserver.message.entity.MessageLikeLog
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class MessageLikeLogJooqRepository(
    private val dsl: DSLContext,
) : MessageLikeLogRepository {
    override fun findByMessageIdInAndUserId(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): List<MessageLikeLog> =
        dsl.selectFrom(MESSAGE_LIKE_LOG)
            .where(MESSAGE_LIKE_LOG.MESSAGE_ID.`in`(messageIds).and(MESSAGE_LIKE_LOG.USER_ID.eq(userId)))
            .fetch()
            .map { it.toMessageLikeLog() }

    private fun MessageLikeLogRecord.toMessageLikeLog(): MessageLikeLog =
        MessageLikeLog(
            messageId = requireNotNull(messageId),
            userId = requireNotNull(userId),
            isLiked = requireNotNull(isLiked),
        ).also {
            it.id = id
            it.createdAt = requireNotNull(createdAtUtc).toInstant()
            it.updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
