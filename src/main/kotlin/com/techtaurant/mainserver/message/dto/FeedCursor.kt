package com.techtaurant.mainserver.message.dto

import com.techtaurant.mainserver.message.enums.FeedSortType
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** 홈 피드에서 메시지 하나의 자리. 최신순은 [sortValue]를 쓰지 않아 0이다. */
data class FeedCursor(
    val sortType: FeedSortType,
    val sortValue: Long,
    val createdAt: Instant,
    val id: UUID,
) {
    fun encode(): String {
        val raw = listOf(sortType.name, sortValue, createdAt, id).joinToString(CURSOR_DELIMITER)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
    }

    companion object {
        private const val CURSOR_DELIMITER = "|"

        // PostgreSQL의 TIMESTAMPTZ가 담을 수 있는 시각이다. 벗어난 시각으로 조회하면 오류가 난다.
        private val STORABLE_TIMES = Instant.parse("-4713-11-24T00:00:00Z")..Instant.parse("+294276-12-31T23:59:59Z")

        /** 읽을 수 없는 커서는 null이다. 모르는 정렬 이름을 최신순으로 바꿔 읽지 않는다. */
        fun decode(cursor: String): FeedCursor? =
            runCatching {
                val parts = String(Base64.getUrlDecoder().decode(cursor)).split(CURSOR_DELIMITER)
                require(parts.size == 4)
                FeedCursor(
                    sortType = FeedSortType.valueOf(parts[0]),
                    sortValue = parts[1].toLong(),
                    createdAt = Instant.parse(parts[2]).also { require(it in STORABLE_TIMES) },
                    id = UUID.fromString(parts[3]),
                )
            }.getOrNull()
    }
}
