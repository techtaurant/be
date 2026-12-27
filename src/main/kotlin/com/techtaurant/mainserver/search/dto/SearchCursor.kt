package com.techtaurant.mainserver.search.dto

import java.time.Instant
import java.util.Base64
import java.util.UUID

data class SearchCursor(
    val nameMatchScore: Int,
    val createdAt: Instant,
    val id: UUID,
) {
    fun encode(): String {
        val raw = "$nameMatchScore$CURSOR_DELIMITER$createdAt$CURSOR_DELIMITER$id"
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
    }

    companion object {
        private const val CURSOR_DELIMITER = "|"

        fun decode(cursor: String): SearchCursor? =
            runCatching {
                val parts = String(Base64.getUrlDecoder().decode(cursor)).split(CURSOR_DELIMITER)
                require(parts.size == 3)
                SearchCursor(
                    nameMatchScore = parts[0].toInt(),
                    createdAt = Instant.parse(parts[1]),
                    id = UUID.fromString(parts[2]),
                )
            }.getOrNull()
    }
}
