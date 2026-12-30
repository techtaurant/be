package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.MessageReposts.Companion.MESSAGE_REPOSTS
import org.jooq.DSLContext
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

    override fun findRepostedMessageIdsIn(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): Set<UUID> =
        dsl.select(MESSAGE_REPOSTS.MESSAGE_ID)
            .from(MESSAGE_REPOSTS)
            .where(MESSAGE_REPOSTS.MESSAGE_ID.`in`(messageIds).and(MESSAGE_REPOSTS.USER_ID.eq(userId)))
            .fetchSet { it.value1()!! }
}
