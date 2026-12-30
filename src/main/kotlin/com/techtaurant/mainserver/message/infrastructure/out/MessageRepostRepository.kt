package com.techtaurant.mainserver.message.infrastructure.out

import java.util.UUID

interface MessageRepostRepository {
    fun insertIfAbsent(
        messageId: UUID,
        userId: UUID,
    ): Boolean

    fun deleteByMessageIdAndUserId(
        messageId: UUID,
        userId: UUID,
    ): Boolean

    fun deleteAllByUserIdAndRevertRepostCount(userId: UUID)

    fun findRepostedMessageIdsIn(
        messageIds: Collection<UUID>,
        userId: UUID,
    ): Set<UUID>
}
