package com.techtaurant.mainserver.message.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.MessageLikeLog.Companion.MESSAGE_LIKE_LOG
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.records.MessageLikeLogRecord
import com.techtaurant.mainserver.message.entity.MessageLikeLog
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class MessageLikeLogJooqRepository(
    private val dsl: DSLContext,
) : MessageLikeLogRepository {
    override fun save(log: MessageLikeLog) {
        val updatedAtUtc = log.updatedAt.atOffset(ZoneOffset.UTC)
        dsl.insertInto(MESSAGE_LIKE_LOG)
            .set(MESSAGE_LIKE_LOG.ID, UuidCreator.getTimeOrderedEpoch())
            .set(MESSAGE_LIKE_LOG.MESSAGE_ID, log.messageId)
            .set(MESSAGE_LIKE_LOG.USER_ID, log.userId)
            .set(MESSAGE_LIKE_LOG.IS_LIKED, log.isLiked)
            .set(MESSAGE_LIKE_LOG.CREATED_AT_UTC, log.createdAt.atOffset(ZoneOffset.UTC))
            .set(MESSAGE_LIKE_LOG.UPDATED_AT_UTC, updatedAtUtc)
            .onConflict(MESSAGE_LIKE_LOG.MESSAGE_ID, MESSAGE_LIKE_LOG.USER_ID)
            .doUpdate()
            .set(MESSAGE_LIKE_LOG.IS_LIKED, log.isLiked)
            .set(MESSAGE_LIKE_LOG.UPDATED_AT_UTC, updatedAtUtc)
            .execute()
    }

    override fun deleteByMessageIdAndUserId(
        messageId: UUID,
        userId: UUID,
    ) {
        dsl.deleteFrom(MESSAGE_LIKE_LOG)
            .where(MESSAGE_LIKE_LOG.MESSAGE_ID.eq(messageId).and(MESSAGE_LIKE_LOG.USER_ID.eq(userId)))
            .execute()
    }

    override fun deleteAllByUserIdAndRevertLikeCount(userId: UUID) {
        val deletedLogs =
            DSL.name("deleted_logs").`as`(
                dsl.deleteFrom(MESSAGE_LIKE_LOG)
                    .where(MESSAGE_LIKE_LOG.USER_ID.eq(userId))
                    .returning(MESSAGE_LIKE_LOG.MESSAGE_ID, MESSAGE_LIKE_LOG.IS_LIKED),
            )
        val score = DSL.`when`(deletedLogs.field(MESSAGE_LIKE_LOG.IS_LIKED)!!.isTrue, 1L).otherwise(-1L)
        dsl.with(deletedLogs)
            .update(MESSAGES)
            .set(MESSAGES.LIKE_COUNT, MESSAGES.LIKE_COUNT.minus(score))
            .from(deletedLogs)
            .where(MESSAGES.ID.eq(deletedLogs.field(MESSAGE_LIKE_LOG.MESSAGE_ID)))
            .execute()
    }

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
