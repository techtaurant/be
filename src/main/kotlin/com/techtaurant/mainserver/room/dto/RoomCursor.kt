package com.techtaurant.mainserver.room.dto

import java.util.Base64
import java.util.UUID

data class RoomCursor(
    val onlineCount: Int,
    val memberCount: Long,
    val id: UUID,
) {
    fun encode(): String {
        val raw = "$onlineCount$CURSOR_DELIMITER$memberCount$CURSOR_DELIMITER$id"
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
    }

    companion object {
        private const val CURSOR_DELIMITER = "|"

        fun decode(cursor: String): RoomCursor? =
            runCatching {
                val decoded = String(Base64.getUrlDecoder().decode(cursor))
                val parts = decoded.split(CURSOR_DELIMITER)
                require(parts.size == 3)
                RoomCursor(onlineCount = parts[0].toInt(), memberCount = parts[1].toLong(), id = UUID.fromString(parts[2]))
            }.getOrNull()
    }
}
