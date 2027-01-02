package com.techtaurant.mainserver.message.application

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.SoftAssertions.assertSoftly
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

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

    @Test
    @DisplayName("화면과 함께 쓰는 입력 표의 글마다 정해 둔 아이디만 찾는다")
    fun parse_casesSharedWithScreen_returnsExpectedHandles() {
        assertParsedById(
            mapOf(
                "josa-after-domain" to MentionCase("https://example.com을 읽었어요 @min", "min"),
                "josa-sentence" to MentionCase("https://example.com입니다."),
                "josa-space-mention" to MentionCase("https://example.com을 @hana님", "hana"),
                "josa-joined-mention" to MentionCase("https://example.com을@hana님"),
                "port-josa" to MentionCase("http://localhost:3000에서 봐요"),
                "paren-balanced" to MentionCase("https://example.com/Foo_(bar)"),
                "paren-nested" to MentionCase("https://example.com/경로_(a(b)) @Soo", "soo"),
                "paren-outer" to MentionCase("(https://example.com/Foo_(bar))."),
                "paren-outer-domain" to MentionCase("문서(https://example.com)를 보세요"),
                "paren-outer-path-josa" to MentionCase("문서(https://example.com/a)를 보세요"),
                "paren-outer-mention" to MentionCase("(https://example.com/a)@hana", "hana"),
                "bracket-outer" to MentionCase("[https://example.com/a[0]]"),
                "punctuation" to MentionCase("https://example.com/a?b=1&c=2, http://example.org/d. https://example.net/e!?"),
                "at-in-path" to MentionCase("https://example.com/@hana"),
                "at-in-query" to MentionCase("HTTP://example.com/@hana?to=@jay @min", "min"),
                "at-in-fragment" to MentionCase("https://example.com/#@hana @jay", "jay"),
                "hangul-domain" to MentionCase("https://예시.한국/메모?검색=가나#요약"),
                "hangul-label" to MentionCase("https://abc한글.com/a 와 https://www.한글abc.kr"),
                "hangul-path" to MentionCase("https://example.com/서울_(도시)의_역사"),
                "multiple-urls" to MentionCase("https://a.com/1 https://b.com/2\nhttps://c.com/3"),
                "newline-mention" to MentionCase("https://example.com/@hana\n@jay", "jay"),
                "comma-joined-domains" to MentionCase("https://a.com,https://b.com"),
                "space-feff" to MentionCase("https://example.com\uFEFF@hana", "hana"),
                "space-ideographic" to MentionCase("https://example.com\u3000@hana", "hana"),
                "space-nbsp" to MentionCase("https://example.com/a\u00A0@hana", "hana"),
                "space-2028" to MentionCase("https://example.com/a\u2028@hana", "hana"),
                "percent-encoded" to MentionCase("https://example.com/a%28b%29?ref=a+b#c"),
                "query-paren" to MentionCase("https://example.com?q=(a) 입니다."),
                "mention-rules" to MentionCase("고마워요@Hana님, (@min.jun.) @HANA @하나 @", "hana", "min.jun"),
                "scheme-only" to MentionCase("https:// @hana", "hana"),
                "path-josa" to MentionCase("https://example.com/docs를 @min", "min"),
                "hangul-tld-josa" to MentionCase("https://예시.한국을 보세요"),
                "domain-paren-text" to MentionCase("https://example.com(공식)"),
                "path-paren-text" to MentionCase("https://example.com/a(공식)"),
                "quotes" to MentionCase("\"https://example.com/a\"라고 <https://example.com/b>"),
                "colon-semicolon-quote" to MentionCase("https://example.com/a: 'https://example.com/b'; https://example.com/c;"),
                "userinfo" to MentionCase("https://example.com@hana @min", "min"),
                "userinfo-password" to MentionCase("https://user:pass@example.com을 @min", "min"),
                "userinfo-hangul" to MentionCase("https://abc한글@example.com @min", "min"),
                "userinfo-password-hangul" to MentionCase("https://user:abc한글@example.com @min", "min"),
                "userinfo-comma" to MentionCase("https://example.com,@hana"),
                "at-after-query" to MentionCase("https://example.com/a?to=x@hana"),
                "userinfo-with-path" to MentionCase("https://user@example.com/@hana?to=@jay"),
                "userinfo-empty" to MentionCase("https://@hana"),
                "path-comma-url" to MentionCase("https://a.com/1,https://b.com/2"),
                "mention-ascii-only" to MentionCase("@\u212Aim @\u017Foon @MIN", "min"),
                "scheme-ascii-only" to MentionCase("http\u017F://example.com/@hana", "hana"),
                "curly-quotes" to MentionCase("“https://example.com/a”라고, ‘https://example.com/b’"),
                "curly-apostrophe-in-path" to MentionCase("https://example.com/It’s_me"),
                "domain-underscore" to MentionCase("https://example.com_a/@hana"),
                "domain-underscore-hangul" to MentionCase("https://example.com_a을 @min", "min"),
                "ipv6-host" to MentionCase("http://[::1]/a @min", "min"),
                "curly-quote-sentence" to MentionCase("“문서는 https://example.com/a”"),
            ),
        )
    }

    @Test
    @DisplayName("주소가 끝난 자리 바로 뒤의 아이디는 찾고, 아직 주소 안인 아이디는 찾지 않는다")
    fun parse_handleRightAfterUrlBoundary_returnsOnlyHandlesOutsideUrl() {
        assertParsedById(
            mapOf(
                "큰따옴표로 감싼 주소" to MentionCase("“https://example.com/a”@hana", "hana"),
                "작은따옴표로 감싼 주소" to MentionCase("‘https://example.com/a’@hana", "hana"),
                "감싸지 않은 둥근 따옴표" to MentionCase("https://example.com/a”@hana"),
                "짝이 다른 둥근 따옴표" to MentionCase("“https://example.com/It’s@hana"),
                "꺾쇠와 곧은 따옴표" to MentionCase("<https://example.com/a>@min \"https://example.com/b\"@hana", "min", "hana"),
                "짝이 맞는 소괄호" to MentionCase("https://example.com/Foo_(bar)@hana"),
                "바깥 대괄호" to MentionCase("[https://example.com/a[0]]@hana", "hana"),
                "짝이 다른 괄호" to MentionCase("https://example.com/(a]@hana", "hana"),
                "엇갈린 괄호" to MentionCase("https://example.com/(a[b)c]@hana"),
                "도메인에 붙은 한글" to MentionCase("https://example.com을/a@hana", "hana"),
                "포트에 붙은 한글" to MentionCase("http://localhost:3000에서/@hana", "hana"),
                "도메인에 붙은 괄호" to MentionCase("https://example.com(공식/@hana)", "hana"),
                "한글로 끝나는 도메인" to MentionCase("https://예시.한국을/@hana"),
                "앞쪽 이름에만 한글이 있는 도메인" to MentionCase("https://abc한글.com/@hana"),
                "밑줄 뒤에 한글이 붙은 도메인" to MentionCase("https://example.com_a을/@hana"),
                "코드 단위가 둘인 글자의 도메인" to MentionCase("https://\uD842\uDFB7.com/@hana"),
                "결합 문자가 있는 도메인" to MentionCase("https://cafe\u0301.com/@hana"),
                "대괄호로 감싼 도메인" to MentionCase("http://[::1]/@hana"),
                "괄호로 감싼 사용자 정보 주소" to MentionCase("(https://user@example.com)@hana", "hana"),
                "도메인 바로 뒤의 물음표와 우물 정자" to MentionCase("https://example.com?to=/@hana https://example.com#/@min"),
                "비어 있는 주소" to MentionCase("https://)@hana", "hana"),
                "공백이 아닌 제어 문자" to MentionCase("https://example.com/a\u001C@hana"),
            ),
        )
    }

    private fun assertParsed(handlesByText: Map<String, List<String>>) {
        assertThat(handlesByText.mapValues { (text, _) -> mentionedHandleParser.parse(text).sorted() }).isEqualTo(handlesByText)
    }

    private fun assertParsedById(casesById: Map<String, MentionCase>) {
        assertSoftly { softly ->
            casesById.forEach { (id, case) ->
                val handles = assertTimeoutPreemptively<List<String>>(Duration.ofSeconds(5), { mentionedHandleParser.parse(case.text) }, id)
                softly.assertThat(handles).`as`("%s: %s", id, case.text).containsExactlyInAnyOrder(*case.handles)
            }
        }
    }

    private class MentionCase(
        val text: String,
        vararg val handles: String,
    )
}
