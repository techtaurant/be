package com.techtaurant.mainserver.search.dto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import java.util.Base64
import java.util.UUID

@DisplayName("검색 커서 인코딩 테스트")
class SearchCursorTest {
    @Test
    @DisplayName("커서를 감쌌다가 풀면 이름 점수, 만든 시각, id가 그대로다")
    fun decode_encodedCursor_returnsSameValue() {
        // Given
        val cursor =
            SearchCursor(
                nameMatchScore = 2,
                createdAt = Instant.parse("2026-03-01T23:59:59.123456Z"),
                id = UUID.fromString("01970000-0000-7000-8000-000000000001"),
            )

        // When
        val decoded = SearchCursor.decode(cursor.encode())

        // Then
        assertThat(decoded).isEqualTo(cursor)
    }

    @Test
    @DisplayName("Base64가 아닌 커서는 null이다")
    fun decode_notBase64_returnsNull() {
        assertThat(SearchCursor.decode("깨진 커서")).isNull()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(
        strings = [
            "커서",
            "2|2026-03-01T23:59:59Z",
            "점수|2026-03-01T23:59:59Z|01970000-0000-7000-8000-000000000001",
            "2|어제|01970000-0000-7000-8000-000000000001",
            "2|2026-03-01T23:59:59Z|글",
        ],
    )
    @DisplayName("값이 빠졌거나 읽을 수 없는 커서는 null이다")
    fun decode_malformedValues_returnsNull(raw: String) {
        // Given
        val cursor = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())

        // When
        val decoded = SearchCursor.decode(cursor)

        // Then
        assertThat(decoded).isNull()
    }
}
