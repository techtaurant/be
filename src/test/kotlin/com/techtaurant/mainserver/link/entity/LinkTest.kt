package com.techtaurant.mainserver.link.entity

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Link 단위 테스트")
class LinkTest {
    @Test
    @DisplayName("정규 주소는 2,048자까지 받고 넘으면 만들 때도 바꿀 때도 거절한다")
    fun canonicalUrl_length_allowsUpTo2048Characters() {
        // Given
        val longestUrl = "https://example.com/".padEnd(2048, 'a')

        // When
        val link = createLink(longestUrl)

        // Then
        assertThat(link.canonicalUrl).isEqualTo(longestUrl)
        assertThatThrownBy { createLink(longestUrl + "a") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { link.canonicalUrl = longestUrl + "a" }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun createLink(canonicalUrl: String): Link =
        Link(title = "링크", url = "https://example.com", summary = "요약", canonicalUrl = canonicalUrl)
}
