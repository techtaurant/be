package com.techtaurant.mainserver.post.entity

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("글 읽는 시간 계산")
class PostReadingMinutesTest {
    @ParameterizedTest(name = "본문 {0}자는 {1}분")
    @CsvSource("0, 0", "1, 1", "500, 1", "501, 2")
    @DisplayName("읽는 시간은 500자마다 1분으로 올림하고, 빈 본문은 0분이다")
    fun calculateReadingMinutes_characterCount_roundsUpPer500Characters(
        characterCount: Int,
        expectedReadingMinutes: Int,
    ) {
        // When
        val readingMinutes = calculateReadingMinutes(characterCount)

        // Then
        assertThat(readingMinutes).isEqualTo(expectedReadingMinutes)
    }
}
