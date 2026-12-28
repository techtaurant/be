package com.techtaurant.mainserver.message.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("글자에서 언급한 아이디 찾기 단위 테스트")
class MentionedHandleParserTest {
    private val mentionedHandleParser = MentionedHandleParser()

    @Test
    @DisplayName("끝의 점과 괄호를 뺀 아이디를 찾고, 주소 안의 골뱅이표와 한글은 아이디로 보지 않는다")
    fun parse_punctuationUrlAndKorean_returnsOnlyHandles() {
        assertParsed(
            mapOf(
                "@min.jun." to listOf("min.jun"),
                "(@hana)" to listOf("hana"),
                "https://example.com/@hana" to emptyList(),
                "@하나" to emptyList(),
            ),
        )
    }

    @Test
    @DisplayName("앞뒤에 붙은 한글은 빼고 소문자로 겹치지 않게 찾으며, 주소 뒤에 따로 쓴 아이디도 찾는다")
    fun parse_koreanNeighborsUppercaseAndTextAfterUrl_returnsDistinctLowercaseHandles() {
        assertParsed(
            mapOf(
                "고마워요@Hana님, @HANA @hana" to listOf("hana"),
                "@db_min-7, @7days_\n@min-" to listOf("7days_", "db_min-7", "min-"),
                "HTTP://example.com/@hana?to=@seoyeon @minjun..." to listOf("minjun"),
                "@ @... @@" to emptyList(),
            ),
        )
    }

    private fun assertParsed(handlesByText: Map<String, List<String>>) {
        assertThat(handlesByText.mapValues { (text, _) -> mentionedHandleParser.parse(text).sorted() }).isEqualTo(handlesByText)
    }
}
