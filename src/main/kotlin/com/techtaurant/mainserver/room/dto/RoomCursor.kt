package com.techtaurant.mainserver.room.dto

import java.util.Base64
import java.util.UUID

data class RoomCursor(
    val memberCount: Long,
    val id: UUID,
) {
    fun encode(): String {
        val raw = "$memberCount$CURSOR_DELIMITER$id"
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
    }

    companion object {
        private const val CURSOR_DELIMITER = "|"

        fun decode(cursor: String): RoomCursor? =
            runCatching {
                val decoded = String(Base64.getUrlDecoder().decode(cursor))
                val parts = decoded.split(CURSOR_DELIMITER)
                require(parts.size == 2)
                RoomCursor(memberCount = parts[0].toLong(), id = UUID.fromString(parts[1]))
            }.getOrNull()
    }
}
