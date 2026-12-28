package com.techtaurant.mainserver.link.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("LinkUrlNormalizer 단위 테스트")
class LinkUrlNormalizerTest {
    @ParameterizedTest
    @MethodSource("canonicalUrls")
    @DisplayName("같은 글을 가리키는 주소는 하나의 정규 주소가 된다")
    fun normalize_readableUrl_returnsCanonicalUrl(
        rawUrl: String,
        canonicalUrl: String,
    ) {
        assertThat(LinkUrlNormalizer.normalize(rawUrl)?.canonicalUrl).isEqualTo(canonicalUrl)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "", "   ", "localhost:3000/a", "ftp://example.com/a", "javascript:alert(1)", "mailto:a@example.org",
            "https://exa mple.com", "http://[::1]/a", "https://example.com:99999/a", "https://example.com\\a",
        ],
    )
    @DisplayName("링크로 읽을 수 없는 주소는 거절한다")
    fun normalize_unreadableUrl_returnsNull(rawUrl: String) {
        assertThat(LinkUrlNormalizer.normalize(rawUrl)).isNull()
    }

    @ParameterizedTest
    @CsvSource(
        "https://www.Example.com/a/?utm_source=x&b=2#top, https://www.example.com/a/?b=2#top",
        "https://user:pw@www.example.org/a?gclid=y, https://www.example.org/a",
        "https://www.example.com/a/?x=1&&utm_source=a&y=2, https://www.example.com/a/?x=1&&y=2",
    )
    @DisplayName("여는 주소는 www., 끝 /, # 뒤를 지키고 추적 파라미터와 사용자 정보만 뺀다")
    fun normalize_readableUrl_returnsUrlToOpen(
        rawUrl: String,
        urlToOpen: String,
    ) {
        assertThat(LinkUrlNormalizer.normalize(rawUrl)?.url).isEqualTo(urlToOpen)
    }

    @ParameterizedTest
    @MethodSource("canonicalUrls")
    @DisplayName("정규 주소와 여는 주소를 다시 정규화해도 그대로다")
    fun normalize_normalizedUrl_returnsSameUrl(rawUrl: String) {
        val normalizedUrl = LinkUrlNormalizer.normalize(rawUrl)

        assertThat(normalizedUrl).isNotNull()
        assertThat(LinkUrlNormalizer.normalize(normalizedUrl!!.canonicalUrl)?.canonicalUrl).isEqualTo(normalizedUrl.canonicalUrl)
        assertThat(LinkUrlNormalizer.normalize(normalizedUrl.url)).isEqualTo(normalizedUrl)
    }

    @Test
    @DisplayName("정규 주소는 2,048자까지 받고 한 글자라도 넘으면 거절한다")
    fun normalize_canonicalUrlLength_allowsUpTo2048Characters() {
        val longestUrl = "https://example.com/".padEnd(2048, 'a')

        assertThat(LinkUrlNormalizer.normalize(longestUrl)?.canonicalUrl).isEqualTo(longestUrl)
        assertThat(LinkUrlNormalizer.normalize(longestUrl + "a")).isNull()
    }

    @Test
    @DisplayName("한글을 인코딩한 정규 주소가 2,048자를 넘으면 거절한다")
    fun normalize_encodedUrlExceedsMaxLength_returnsNull() {
        assertThat(LinkUrlNormalizer.normalize("https://example.com/${"가".repeat(200)}")).isNotNull()
        assertThat(LinkUrlNormalizer.normalize("https://example.com/${"가".repeat(300)}")).isNull()
    }

    companion object {
        @JvmStatic
        fun canonicalUrls(): List<Arguments> =
            listOf(
                arguments("https://www.Example.com/a/?utm_source=x&b=2#top", "https://example.com/a?b=2"),
                arguments("http://example.com/a", "https://example.com/a"),
                arguments("  WWW.example.com/a  ", "https://example.com/a"),
                arguments("HTTPS://Example.com/a", "https://example.com/a"),
                arguments("https://example.com/a///", "https://example.com/a"),
                arguments("https://example.com/a?", "https://example.com/a"),
                arguments("https://example.com/a?utm_source=x&gclid=y", "https://example.com/a"),
                arguments("https://example.com/", "https://example.com"),
                arguments("https://example.com/Docs/A", "https://example.com/Docs/A"),
                arguments("https://example.com/a?b=2&c=3", "https://example.com/a?b=2&c=3"),
                arguments("https://example.com/a?c=3&b=2", "https://example.com/a?c=3&b=2"),
                arguments("https://example.com/a?ref=home&x=1", "https://example.com/a?x=1"),
                arguments("https://example.com:8443/a", "https://example.com:8443/a"),
                arguments("example.com:8443/a", "https://example.com:8443/a"),
                arguments("https://example.com:443/a", "https://example.com/a"),
                arguments("http://example.com:80/a", "https://example.com/a"),
                arguments("https://bücher.example/", "https://xn--bcher-kva.example"),
                arguments("https://ko.wikipedia.org/wiki/링크", "https://ko.wikipedia.org/wiki/%EB%A7%81%ED%81%AC"),
                arguments("https://example.com/a/../b/./c", "https://example.com/b/c"),
                arguments("https://user:pw@example.org/a", "https://example.org/a"),
                arguments(
                    "https://web.archive.org/web/2020/https://example.com/a",
                    "https://web.archive.org/web/2020/https://example.com/a",
                ),
                arguments("https://m.example.com/a", "https://m.example.com/a"),
                arguments("http://example.com:443/a", "https://example.com/a"),
                arguments("https://example.com/a?UTM_Source=x&utm_id=1&x=1", "https://example.com/a?x=1"),
                arguments("https://example.com/a?flag&x=1", "https://example.com/a?flag&x=1"),
                arguments("https://example.com/a?x=1&&y=2", "https://example.com/a?x=1&&y=2"),
                arguments("https://example.com/a?x=1&", "https://example.com/a?x=1&"),
                arguments("https://example.com/a?&x=1", "https://example.com/a?&x=1"),
                arguments("https://example.com/a?utm_source=a&&x=1", "https://example.com/a?&x=1"),
                arguments("https://example.com/a?x=1&utm_source=a&&y=2", "https://example.com/a?x=1&&y=2"),
                arguments("https://example.com/a?x=1&utm_source=a", "https://example.com/a?x=1"),
                arguments("https://example.com/a?utm_source=a&", "https://example.com/a"),
                arguments("https://example.com/a?&", "https://example.com/a"),
                arguments("https://ko.wikipedia.org/wiki/%eb%a7%81%ed%81%ac", "https://ko.wikipedia.org/wiki/%EB%A7%81%ED%81%AC"),
                arguments("https://example.com/%7Euser", "https://example.com/~user"),
                arguments("https://example.com./a", "https://example.com/a"),
                arguments("https://www.com/a", "https://www.com/a"),
                arguments("http://127.0.0.1/a", "https://127.0.0.1/a"),
                arguments("http://2130706433/a", "https://127.0.0.1/a"),
            )
    }
}
