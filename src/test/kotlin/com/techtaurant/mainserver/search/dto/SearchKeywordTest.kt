package com.techtaurant.mainserver.search.dto

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("검색어 정리 테스트")
class SearchKeywordTest {
    @Test
    @DisplayName("검색어는 앞뒤 공백을 떼고 소문자로 바꿔 찾는다")
    fun searchKeyword_withSpacesAndUpperCase_isTrimmedAndLowercased() {
        // When
        val keyword = SearchKeyword("  PostgreSQL ")

        // Then
        assertThat(keyword.value).isEqualTo("postgresql")
        assertThat(keyword.isSingleCharacter).isFalse()
    }

    @Test
    @DisplayName("이모지 하나는 한 글자 검색어다")
    fun searchKeyword_withOneEmoji_isSingleCharacter() {
        // When
        val keyword = SearchKeyword("🚀")

        // Then
        assertThat(keyword.value).isEqualTo("🚀")
        assertThat(keyword.isSingleCharacter).isTrue()
    }
}
