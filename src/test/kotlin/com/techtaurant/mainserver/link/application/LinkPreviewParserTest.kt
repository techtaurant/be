package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("링크 미리보기 제목과 설명 읽기")
class LinkPreviewParserTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("pages")
    @DisplayName("문서의 문자 인코딩과 메타 정보 우선순위에 맞춰 제목과 설명을 읽는다")
    fun parse_html_extractsPreview(
        page: Success,
        expected: LinkPreview,
    ) {
        // When
        val preview = LinkPreviewParser.parse(page)

        // Then
        assertThat(preview).isEqualTo(expected)
    }

    companion object {
        @JvmStatic
        fun pages(): List<Arguments> {
            // Given
            val title = "<title> 기본   제목 </title>"
            val twitter = """<meta name="twitter:title" content="트위터">"""
            val og = """<meta property="og:title" content="  공유 제목  ">"""
            val longTitle = "가".repeat(200)
            val summary = "나".repeat(500)
            val longPage =
                """<title>${longTitle}끝</title><meta name="description" content="기본"><meta property="og:description" content="${summary}끝">"""
            val korean = """<title>한글 &amp; 기호</title><meta name="description" content="설명">"""
            val extended = """<title>똠</title><meta name="description" content="펲">"""
            val emptyOg = """<meta property="og:title" content="&#0;"><meta property="og:description" content="&#0;">"""
            val emptyTwitter = """<meta name="twitter:title" content="&#0;">"""
            val description = """<meta name="description" content="기본 설명">"""
            val emptyPage = """<title>&#0;</title><meta name="description" content="&#0;">"""

            fun page(
                name: String,
                html: String,
                encoding: String? = null,
                header: String? = encoding,
            ) = named(name, Success(html.toByteArray(charset(encoding ?: "UTF-8")), header, "https://example.com"))
            return listOf(
                Arguments.of(page("공유 제목을 먼저 쓴다", title + twitter + og), LinkPreview("공유 제목", "")),
                Arguments.of(page("공유 제목이 없으면 트위터 제목을 쓴다", title + twitter), LinkPreview("트위터", "")),
                Arguments.of(page("문서 제목만 있으면 공백을 정리해 쓴다", title), LinkPreview("기본 제목", "")),
                Arguments.of(page("제목과 공유 설명을 각각 200자와 500자로 자른다", longPage), LinkPreview(longTitle, summary)),
                Arguments.of(page("EUC-KR 문서의 한글과 특수 문자를 그대로 읽는다", korean, "EUC-KR"), LinkPreview("한글 & 기호", "설명")),
                Arguments.of(page("문서에만 EUC-KR이 있다", "<meta charset=EUC-KR>$korean", "EUC-KR", null), LinkPreview("한글 & 기호", "설명")),
                Arguments.of(page("헤더에 EUC-KR을 지정해도 확장 음절을 읽는다", extended, "MS949", "EUC-KR"), LinkPreview("똠", "펲")),
                Arguments.of(page("문서에만 EUC-KR을 지정해도 확장 음절을 읽는다", "<meta charset=EUC-KR>$extended", "MS949", null), LinkPreview("똠", "펲")),
                Arguments.of(page("공유 정보가 NUL뿐이면 트위터 제목과 기본 설명을 쓴다", emptyOg + twitter + title + description), LinkPreview("트위터", "기본 설명")),
                Arguments.of(page("공유 제목과 트위터 제목이 NUL뿐이면 문서 제목을 쓴다", emptyOg + emptyTwitter + title), LinkPreview("기본 제목", "")),
                Arguments.of(page("제목과 설명이 모두 NUL뿐이면 빈 결과를 돌려준다", emptyOg + emptyTwitter + emptyPage), LinkPreview(null, "")),
            )
        }
    }
}
