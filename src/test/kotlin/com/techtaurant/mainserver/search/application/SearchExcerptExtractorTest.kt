package com.techtaurant.mainserver.search.application

import com.techtaurant.mainserver.search.dto.SearchExcerptResponse
import com.techtaurant.mainserver.search.dto.SearchKeyword
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("검색 발췌 단위 테스트")
class SearchExcerptExtractorTest {
    private val searchExcerptExtractor = SearchExcerptExtractor()

    @Test
    @DisplayName("첫 일치의 앞 40자와 검색어 뒤 90자를 자르고, 잘린 쪽을 알린다")
    fun extractAroundMatch_longTextOnBothSides_cutsBothSides() {
        // When
        val excerpt = extractAroundMatch("${LEADING_TEXT}검색어$TRAILING_TEXT", "검색어")

        // Then
        assertThat(excerpt)
            .isEqualTo(SearchExcerptResponse(text = "${"가".repeat(40)}검색어${"나".repeat(90)}", isCutAtStart = true, isCutAtEnd = true))
    }

    @Test
    @DisplayName("검색어가 여러 번 나와도 첫 일치를 기준으로 자른다")
    fun extractAroundMatch_multipleMatches_cutsAroundFirstMatch() {
        // Given
        val plainText = "${LEADING_TEXT}검색어${"다".repeat(10)}검색어${TRAILING_TEXT}검색어"

        // When
        val excerpt = extractAroundMatch(plainText, "검색어")

        // Then
        assertThat(excerpt?.text).isEqualTo("${"가".repeat(40)}검색어${"다".repeat(10)}검색어${"나".repeat(77)}")
    }

    @Test
    @DisplayName("대소문자를 가리지 않고 찾으며, 자른 글자는 원문의 대소문자를 지킨다")
    fun extractAroundMatch_differentCase_keepsOriginalCase() {
        // When
        val excerpt = extractAroundMatch("${"a".repeat(50)}PostgreSQL 18", "postgresql")

        // Then
        assertThat(excerpt)
            .isEqualTo(SearchExcerptResponse(text = "${"a".repeat(40)}PostgreSQL 18", isCutAtStart = true, isCutAtEnd = false))
    }

    @Test
    @DisplayName("일치 앞의 글자가 40자보다 적으면 처음부터 보이고 앞은 잘리지 않는다")
    fun extractAroundMatch_shortLeadingText_startsFromBeginning() {
        // When
        val excerpt = extractAroundMatch("짧은 앞검색어$TRAILING_TEXT", "검색어")

        // Then
        assertThat(excerpt)
            .isEqualTo(SearchExcerptResponse(text = "짧은 앞검색어${"나".repeat(90)}", isCutAtStart = false, isCutAtEnd = true))
    }

    @Test
    @DisplayName("앞뒤가 모두 짧은 글은 자르지 않고, 검색어 앞뒤의 공백은 떼고 찾는다")
    fun extractAroundMatch_shortText_returnsWholeText() {
        // When
        val excerpt = extractAroundMatch("앞 검색어 뒤", " 검색어 ")

        // Then
        assertThat(excerpt).isEqualTo(SearchExcerptResponse(text = "앞 검색어 뒤", isCutAtStart = false, isCutAtEnd = false))
    }

    @Test
    @DisplayName("이모지도 한 글자로 세고 반쪽으로 자르지 않는다")
    fun extractAroundMatch_emojis_countsCodePoints() {
        // When
        val excerpt = extractAroundMatch("${"😀".repeat(45)}한글${"🚀".repeat(95)}", "한글")

        // Then
        assertThat(excerpt)
            .isEqualTo(SearchExcerptResponse(text = "${"😀".repeat(40)}한글${"🚀".repeat(90)}", isCutAtStart = true, isCutAtEnd = true))
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["   ", "없는낱말"])
    @DisplayName("검색어가 공백뿐이거나 일치가 없으면 일치 둘레의 발췌도 없다")
    fun extractAroundMatch_noMatch_returnsNull(keyword: String) {
        // When
        val excerpt = extractAroundMatch("아무 글자", keyword)

        // Then
        assertThat(excerpt).isNull()
    }

    @Test
    @DisplayName("마크다운 기호와 코드 울타리, 표의 구분 줄을 걷고 한 줄 평문으로 만든다")
    fun extract_markdown_returnsSingleLinePlainText() {
        // Given
        val content =
            """
            ## 제목

            바꾼 건 `io_method` 하나예요. **맞춘 설정** [링크 글자](https://example.com)

            ~~~ini
            io_method = 'io_uring'
            ~~~

            | 지표 | 17 |
            | --- | --- |
            | p50 | 2.9 s |

            > 인용
            - 목록
            """.trimIndent()

        // When
        val excerpt = searchExcerptExtractor.extract(content, SearchKeyword("제목"))

        // Then
        assertThat(excerpt?.text)
            .isEqualTo("제목 바꾼 건 io_method 하나예요. 맞춘 설정 링크 글자 io_method = 'io_uring' 지표 17 p50 2.9 s 인용 목록")
    }

    @Test
    @DisplayName("검색어가 링크 주소에만 있으면 평문의 앞 130자를 준다")
    fun extract_keywordOnlyInLinkUrl_returnsFirst130Characters() {
        // Given
        val content = "[공식 문서](https://example.com/postgresql) $TRAILING_TEXT"

        // When
        val excerpt = searchExcerptExtractor.extract(content, SearchKeyword("postgresql"))

        // Then
        assertThat(excerpt)
            .isEqualTo(SearchExcerptResponse(text = "공식 문서 ${"나".repeat(124)}", isCutAtStart = false, isCutAtEnd = true))
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", " \n\n ", "```\n```"])
    @DisplayName("본문이 비었거나 평문으로 바꾼 뒤 남는 글자가 없으면 발췌도 없다")
    fun extract_emptyPlainText_returnsNull(content: String) {
        // When
        val excerpt = searchExcerptExtractor.extract(content, SearchKeyword("postgresql"))

        // Then
        assertThat(excerpt).isNull()
    }

    @Test
    @DisplayName("줄바꿈 없는 공백과 전각 공백도 이어진 공백과 함께 한 칸으로 줄인다")
    fun extract_noBreakAndFullWidthSpaces_collapsesToSingleSpace() {
        // When
        val excerpt = searchExcerptExtractor.extract("비동기\u00A0I/O와\u3000\u00A0 인덱스\u3000튜닝", SearchKeyword("비동기"))

        // Then
        assertThat(excerpt?.text).isEqualTo("비동기 I/O와 인덱스 튜닝")
    }

    private fun extractAroundMatch(
        plainText: String,
        keyword: String,
    ): SearchExcerptResponse? = searchExcerptExtractor.extractAroundMatch(plainText, SearchKeyword(keyword))

    companion object {
        private val LEADING_TEXT = "가".repeat(100)
        private val TRAILING_TEXT = "나".repeat(200)
    }
}
