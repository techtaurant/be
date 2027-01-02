package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageReposts.Companion.MESSAGE_REPOSTS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class MessageRepostJooqRepository(
    private val dsl: DSLContext,
) : MessageRepostRepository {
    override fun insertIfAbsent(
        messageId: UUID,
        userId: UUID,
    ): Boolean =
        dsl.insertInto(MESSAGE_REPOSTS)
            .set(MESSAGE_REPOSTS.MESSAGE_ID, messageId)
            .set(MESSAGE_REPOSTS.USER_ID, userId)
            .set(MESSAGE_REPOSTS.CREATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
            .onConflict(MESSAGE_REPOSTS.MESSAGE_ID, MESSAGE_REPOSTS.USER_ID)
            .doNothing()
            .execute() == 1

    override fun deleteByMessageIdAndUserId(
        messageId: UUID,
        userId: UUID,
    ): Boolean =
        dsl.deleteFrom(MESSAGE_REPOSTS)
            .where(MESSAGE_REPOSTS.MESSAGE_ID.eq(messageId).and(MESSAGE_REPOSTS.USER_ID.eq(userId)))
            .execute() == 1

    override fun deleteAllByUserIdAndRevertRepostCount(userId: UUID) {
        val deletedReposts =
            DSL.name("deleted_reposts").`as`(
                dsl.deleteFrom(MESSAGE_REPOSTS).where(MESSAGE_REPOSTS.USER_ID.eq(userId)).returning(MESSAGE_REPOSTS.MESSAGE_ID),
            )
        dsl.with(deletedReposts)
            .update(MESSAGES)
            .set(MESSAGES.REPOST_COUNT, MESSAGES.REPOST_COUNT.minus(1L))
            .from(deletedReposts)
            .where(MESSAGES.ID.eq(deletedReposts.field(MESSAGE_REPOSTS.MESSAGE_ID)))
            .execute()
    }

    override fun findRepostedMessageIdsIn(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): Set<UUID> =
        dsl.select(MESSAGE_REPOSTS.MESSAGE_ID)
            .from(MESSAGE_REPOSTS)
            .where(MESSAGE_REPOSTS.MESSAGE_ID.`in`(messageIds).and(MESSAGE_REPOSTS.USER_ID.eq(userId)))
            .fetchSet { it.value1()!! }

    override fun findRepostedMessageIds(
        userId: UUID,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition> =
        dsl.select(MESSAGE_REPOSTS.MESSAGE_ID, MESSAGE_REPOSTS.CREATED_AT_UTC)
            .from(MESSAGE_REPOSTS)
            .join(MESSAGES).on(MESSAGES.ID.eq(MESSAGE_REPOSTS.MESSAGE_ID))
            .where(MESSAGE_REPOSTS.USER_ID.eq(userId))
            .and(cursor?.let { isRepostedBefore(it) } ?: DSL.noCondition())
            .and(MessageConditions.visibleRootMessage(userId))
            .orderBy(MESSAGE_REPOSTS.CREATED_AT_UTC.desc(), MESSAGE_REPOSTS.MESSAGE_ID.desc())
            .limit(limit)
            .fetch { MessageTimelinePosition(it.value1()!!, it.value2()!!.toInstant()) }

    private fun isRepostedBefore(cursor: MessageTimelineCursor): Condition =
        DSL.row(MESSAGE_REPOSTS.CREATED_AT_UTC, MESSAGE_REPOSTS.MESSAGE_ID)
            .lt(cursor.createdAt.atOffset(ZoneOffset.UTC), cursor.messageId)
}
