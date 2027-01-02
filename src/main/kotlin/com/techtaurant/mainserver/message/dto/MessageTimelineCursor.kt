package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.NEXT
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection.PREVIOUS
import java.time.Instant
import java.util.Base64
import java.util.UUID

data class MessageTimelineCursor(
    val direction: MessageTimelineDirection,
    val createdAt: Instant,
    val messageId: UUID,
    val includesMessage: Boolean = false,
) {
    fun encode(): String {
        val raw = listOf(direction, createdAt, messageId, includesMessage).joinToString(CURSOR_DELIMITER)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
    }

    companion object {
        private const val CURSOR_DELIMITER = "|"

        // PostgreSQL의 TIMESTAMPTZ가 담지 못하는 시각을 조건에 넣으면 조회가 실패한다.
        private val READABLE_CREATED_AT = Instant.parse("0001-01-01T00:00:00Z")..Instant.parse("9999-12-31T23:59:59.999999Z")

        fun decode(cursor: String): MessageTimelineCursor? =
            runCatching {
                val parts = String(Base64.getUrlDecoder().decode(cursor)).split(CURSOR_DELIMITER)
                require(parts.size == 4)
                val createdAt = Instant.parse(parts[1])
                require(createdAt in READABLE_CREATED_AT)
                MessageTimelineCursor(
                    direction = MessageTimelineDirection.valueOf(parts[0]),
                    createdAt = createdAt,
                    messageId = UUID.fromString(parts[2]),
                    includesMessage = parts[3].toBooleanStrict(),
                )
            }.getOrNull()
    }
}

data class MessageTimelinePosition(
    val messageId: UUID,
    val createdAt: Instant,
) {
    fun toCursor(direction: MessageTimelineDirection): MessageTimelineCursor = MessageTimelineCursor(direction, createdAt, messageId)
}

data class UserReplyPosition(
    val reply: MessageTimelinePosition,
    val rootMessageId: UUID,
)

/** 오래된 것부터 놓인 한 쪽에서 앞뒤로 이어 읽을 커서. */
data class MessageTimelinePageCursors(
    val previousCursor: String?,
    val hasPrevious: Boolean,
    val nextCursor: String?,
    val hasNext: Boolean,
) {
    companion object {
        fun of(
            readCursor: MessageTimelineCursor?,
            positions: List<MessageTimelinePosition>,
            hasMore: Boolean,
        ): MessageTimelinePageCursors {
            val readsNext = readCursor?.direction == NEXT
            val hasPrevious = readsNext || hasMore
            val hasNext = if (readsNext) hasMore else readCursor != null
            val previousCursor = positions.firstOrNull()?.toCursor(PREVIOUS) ?: readCursor?.turnTo(PREVIOUS)
            val nextCursor = positions.lastOrNull()?.toCursor(NEXT) ?: readCursor?.turnTo(NEXT)
            return MessageTimelinePageCursors(
                previousCursor = previousCursor?.takeIf { hasPrevious }?.encode(),
                hasPrevious = hasPrevious,
                nextCursor = nextCursor?.encode(),
                hasNext = hasNext,
            )
        }

        private fun MessageTimelineCursor.turnTo(direction: MessageTimelineDirection): MessageTimelineCursor =
            if (this.direction == direction) this else copy(direction = direction, includesMessage = true)
    }
}
