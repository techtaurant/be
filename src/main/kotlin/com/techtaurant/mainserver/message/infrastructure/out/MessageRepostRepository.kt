package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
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

    /** 리포스트한 것 가운데 볼 수 있는 것을 [cursor]보다 오래된 것부터 고른다. createdAt은 메시지를 쓴 시각이 아니라 리포스트한 시각이다. */
    fun findRepostedMessageIds(
        userId: UUID,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition>
}
