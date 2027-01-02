package com.techtaurant.mainserver.post.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource

@DisplayName("글 원문 줄 추출 단위 테스트")
class PostLineExtractorTest {
    private val postLineExtractor = PostLineExtractor()

    @Test
    @DisplayName("문단과 목록의 줄만 나오고 빈 줄, 제목, 표의 줄은 나오지 않는다")
    fun extract_paragraphHeadingListAndTable_returnsParagraphAndListLines() {
        // Given
        val content =
            """
            비동기 I/O를 켜면 읽기가 빨라진다.
            #성능 태그로 모은 글이다.

            ## 제목
            - 첫째 항목
            - 둘째 항목

            | 항목 | 값 |
            |---|---|
            | 워커 | 4 |
            """.trimIndent()

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.map { it.lineNumber to it.isCode })
            .containsExactly(1 to false, 2 to false, 5 to false, 6 to false)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fencedContents")
    @DisplayName("울타리 안의 줄만 코드 줄로 나오고 울타리 줄은 나오지 않는다")
    fun extract_fencedCode_marksOnlyInnerLinesAsCode(
        situation: String,
        content: String,
        expectedLines: List<Pair<Int, Boolean>>,
    ) {
        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.map { it.lineNumber to it.isCode }).isEqualTo(expectedLines)
    }

    @Test
    @DisplayName("같은 글자의 줄은 위에서부터 순번이 붙은 id를 받는다")
    fun extract_repeatedLine_numbersIdsFromTop() {
        // Given
        val content =
            """
            ~~~js
            function open() {
            }
            function close() {
            }
            ~~~
            """.trimIndent()

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.filter { it.lineNumber in listOf(3, 5) }.map { it.id })
            .containsExactly("d10b36aa-1", "d10b36aa-2")
    }

    @Test
    @DisplayName("줄바꿈이 CRLF나 CR이어도 LF와 같은 id와 줄 번호를 받는다")
    fun extract_crlfCrAndLf_returnsSameIdsAndLineNumbers() {
        // Given
        val lfContent =
            """
            ## 측정

            비동기 I/O를 켜면 읽기가 빨라진다.

            - 워커 수는 코어 수와 같게 둔다.

            ~~~ini
            io_method = io_uring
            ~~~
            """.trimIndent()
        val crlfContent = lfContent.replace("\n", "\r\n")
        val crContent = lfContent.replace("\n", "\r")

        // When
        val lfLines = postLineExtractor.extract(lfContent)
        val crlfLines = postLineExtractor.extract(crlfContent)
        val crLines = postLineExtractor.extract(crContent)

        // Then
        val expectedIdsAndLineNumbers = arrayOf("a8ea50b2-1" to 3, "3d46bae5-1" to 5, "6345fb7a-1" to 8)
        assertThat(lfLines.map { it.id to it.lineNumber }).containsExactly(*expectedIdsAndLineNumbers)
        assertThat(crlfLines.map { it.id to it.lineNumber }).containsExactly(*expectedIdsAndLineNumbers)
        assertThat(crLines.map { it.id to it.lineNumber }).containsExactly(*expectedIdsAndLineNumbers)
    }

    @Test
    @DisplayName("mermaid 울타리 안의 줄과 이미지만 있는 줄은 나오지 않는다")
    fun extract_mermaidAndImageOnlyLine_areExcluded() {
        // Given
        val content =
            """
            앞의 문단이다.

            ~~~mermaid
            graph TD
            ~~~

            ![구조](https://example.com/architecture.png)

            뒤의 문단이다.
            """.trimIndent()

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.map { it.lineNumber to it.isCode }).containsExactly(1 to false, 9 to false)
    }

    @Test
    @DisplayName("한 줄만 고치면 고치지 않은 줄의 id는 그대로다")
    fun extract_oneLineEdited_keepsOtherLineIds() {
        // Given
        val originalContent = "첫째 줄\n둘째 줄\n셋째 줄\n넷째 줄"
        val editedContent = "첫째 줄\n고친 둘째 줄\n셋째 줄\n넷째 줄"

        // When
        val originalIds = postLineExtractor.extract(originalContent).map { it.id }
        val editedIds = postLineExtractor.extract(editedContent).map { it.id }

        // Then
        assertThat(originalIds).hasSize(4)
        assertThat(editedIds).hasSize(4)
        assertThat(editedIds[1]).isNotEqualTo(originalIds[1])
        assertThat(editedIds - editedIds[1]).isEqualTo(originalIds - originalIds[1])
    }

    @Test
    @DisplayName("줄의 글자는 앞의 공백과 Markdown 기호를 그대로 두고 끝의 공백만 뗀다")
    fun extract_markdownAndSurroundingSpaces_trimsOnlyLineEnd() {
        // Given
        val content = "- **워커** 수  \n  - `코어` 수와 같다\t"

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.map { it.content }).containsExactly("- **워커** 수", "  - `코어` 수와 같다")
    }

    @Test
    @DisplayName("줄 끝에 공백이 있어도 공백이 없는 줄과 같은 id를 받는다")
    fun extract_trailingSpaces_returnsSameId() {
        // Given
        val content = "- 워커 수는 코어 수와 같게 둔다. \t "

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines.map { it.id }).containsExactly("3d46bae5-1")
    }

    @Test
    @DisplayName("본문이 비었으면 줄이 나오지 않는다")
    fun extract_emptyContent_returnsNoLines() {
        // Given
        val content = ""

        // When
        val lines = postLineExtractor.extract(content)

        // Then
        assertThat(lines).isEmpty()
    }

    companion object {
        @JvmStatic
        fun fencedContents(): List<Arguments> =
            listOf(
                arguments(
                    "가운데가 빈 코드 세 줄",
                    "```kotlin\nval first = 1\n\nval second = 2\n```",
                    listOf(2 to true, 4 to true),
                ),
                arguments(
                    "인용 안의 울타리",
                    "> ~~~js\n> const count = 1\n> ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 안에 들여쓴 울타리",
                    "- 항목\n  ~~~js\n  const count = 1\n  ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 3 to true, 6 to false),
                ),
                arguments(
                    "목록 표시와 같은 줄에서 연 울타리",
                    "- ~~~js\n  const count = 1\n  ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "한 줄에서 열고 닫은 백틱 세 개는 울타리가 아니다",
                    "```npm test``` 명령으로 돌린다.\n\n뒤의 문단이다.",
                    listOf(1 to false, 3 to false),
                ),
                arguments(
                    "언어 이름이 붙은 울타리 줄은 코드를 닫지 않는다",
                    "~~~md\n~~~js\nconst count = 1\n~~~",
                    listOf(2 to true, 3 to true),
                ),
                arguments(
                    "인용 밖의 코드에서 꺾쇠만 있는 줄",
                    "~~~jsx\n<Button\n>\n~~~",
                    listOf(2 to true, 3 to true),
                ),
                arguments(
                    "인용 안에서 닫지 않은 울타리는 인용과 함께 끝난다",
                    "> ~~~js\n> const count = 1\n뒤의 문단이다.",
                    listOf(2 to true, 3 to false),
                ),
                arguments(
                    "네 칸 들여 쓴 울타리 줄은 바깥 코드를 닫지 않는다",
                    "~~~md\n1. 단계\n\n    ~~~js\n    run()\n    ~~~\n~~~\n\n뒤의 문단이다.\n\n## 제목",
                    listOf(2 to true, 4 to true, 5 to true, 6 to true, 9 to false),
                ),
                arguments(
                    "탭으로 들여 쓴 울타리 줄은 바깥 코드를 닫지 않는다",
                    "~~~md\n\t~~~\n~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "인용 안에서 네 칸 들여 쓴 울타리 줄은 바깥 코드를 닫지 않는다",
                    "> ~~~md\n>     ~~~\n> ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 안에서 네 칸 더 들여 쓴 울타리 줄은 바깥 코드를 닫지 않는다",
                    "- 항목\n  ~~~md\n      ~~~\n  ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 3 to true, 6 to false),
                ),
                arguments(
                    "세 칸 들여 쓴 울타리 줄은 코드를 닫는다",
                    "~~~js\nconst count = 1\n   ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 안에서 네 칸 들여 써서 연 울타리는 같은 자리의 울타리 줄이 닫는다",
                    "1. 단계\n\n    ~~~js\n    run()\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "인용 표시 뒤의 한 칸은 들여쓰기로 세지 않는다",
                    ">~~~js\n> run()\n>    ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "인용 안의 목록에서 연 울타리",
                    "> - ~~~js\n>   run()\n>   ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "여는 줄보다 짧은 백틱은 코드를 닫지 않는다",
                    "````md\n```js\nrun()\n```\n````\n\n뒤의 문단이다.",
                    listOf(2 to true, 3 to true, 4 to true, 7 to false),
                ),
                arguments(
                    "여는 줄과 다른 글자의 울타리는 코드를 닫지 않는다",
                    "~~~md\n```\nrun()\n```\n~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 3 to true, 4 to true, 7 to false),
                ),
                arguments(
                    "코드 안에서 제목, 표, 이미지처럼 생긴 줄",
                    "~~~md\n# 주석\n| 항목 | 값 |\n![구조](https://example.com/a.png)\n~~~",
                    listOf(2 to true, 3 to true, 4 to true),
                ),
                arguments(
                    "목록 밖에서 한 칸 들여 연 울타리를 네 칸 들여 쓴 줄은 닫지 않는다",
                    " ~~~md\n    ~~~\n ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 밖에서 한 칸 들여 연 울타리를 세 칸 들여 쓴 줄은 닫는다",
                    " ~~~js\nrun()\n   ~~~\n\n뒤의 문단이다.",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 밖에서 빈 줄 뒤에 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "앞의 문단이다.\n\n    ~~~\n\n뒤의 문단이다.\n\n## 제목",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "글머리 목록 안에서 네 칸 들여 연 울타리",
                    "- 항목\n\n    ~~~js\n    run()\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "두 자리 번호 목록 안에서 네 칸 들여 연 울타리",
                    "10. 단계\n\n    ~~~js\n    run()\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "두 겹 목록 안에서 여섯 칸 들여 연 울타리",
                    "- 바깥 항목\n  - 안쪽 항목\n\n      ~~~js\n      run()\n      ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 2 to false, 5 to true, 8 to false),
                ),
                arguments(
                    "목록이 끝난 뒤에 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n\n목록 뒤의 문단이다.\n\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "목록이 끝난 뒤에 한 칸 들여 연 울타리를 네 칸 들여 쓴 줄은 닫지 않는다",
                    "- 항목\n\n목록 뒤의 문단이다.\n\n ~~~md\n    ~~~\n ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 3 to false, 6 to true, 9 to false),
                ),
                arguments(
                    "목록 밖의 인용에서 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "> 앞의 문단이다.\n>\n>     ~~~\n>\n> 뒤의 문단이다.",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "목록 안의 인용이 끝난 뒤에 같은 항목에서 네 칸 들여 연 울타리",
                    "10. 항목\n    > 인용이다.\n\n    ~~~js\n    run()\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 2 to false, 5 to true, 8 to false),
                ),
                arguments(
                    "목록 안에서 세 칸 들여 연 울타리를 여섯 칸 들여 쓴 줄은 닫지 않는다",
                    "- 항목\n\n   ~~~md\n      ~~~\n   ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "빈 줄 없이 이어진 글은 목록을 끝내지 않아 네 칸 들여 연 울타리가 코드를 연다",
                    "10. 항목\n이어진 글이다.\n    ~~~js\n    run()\n    ~~~\n\n뒤의 문단이다.",
                    listOf(1 to false, 2 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "목록 안에서 항목 내용보다 네 칸 더 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n\n      ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "빈 줄 뒤에 항목 내용보다 덜 들여 쓴 글이 나오면 목록 밖의 울타리로 본다",
                    "- 항목\n\n 문단\n\n ~~~md\n    ~~~\n ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 6 to true, 9 to false),
                ),
                arguments(
                    "목록 안의 인용에서 연 울타리는 인용 안의 들여쓰기만 센다",
                    "- 항목\n  > ~~~md\n  >     ~~~\n  > run()\n  > ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to true, 4 to true, 7 to false),
                ),
                arguments(
                    "목록 안의 인용에서 한 칸 들여 연 울타리도 인용 안의 들여쓰기만 센다",
                    "- 항목\n  >  ~~~md\n  >     ~~~\n  > run()\n  > ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to true, 4 to true, 7 to false),
                ),
                arguments(
                    "안쪽 목록이 끝나면 바깥 항목보다 네 칸 더 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 바깥 항목\n  - 안쪽 항목\n\n  바깥 항목의 글\n\n      ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 4 to false, 6 to false, 8 to false),
                ),
                arguments(
                    "인용 안의 목록은 인용 밖에서 네 칸 들여 쓴 울타리 표시를 열지 않는다",
                    "> - 항목\n\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "목록 안의 인용에 목록이 있어도 인용이 끝나면 바깥 항목에서 연 울타리로 본다",
                    "- 항목\n  > - 인용 속 항목\n\n    ~~~js\n    run()\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 5 to true, 8 to false),
                ),
                arguments(
                    "인용 속 목록이 두 겹이어도 인용이 끝나면 바깥 항목에서 연 울타리로 본다",
                    "- 항목\n  > - 인용 속 바깥 항목\n  >   - 인용 속 안쪽 항목\n\n    ~~~js\n    run()\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 3 to false, 6 to true, 9 to false),
                ),
                arguments(
                    "두 겹 목록에서 인용과 안쪽 항목이 끝나면 바깥 항목에서 연 울타리로 본다",
                    "- 바깥 항목\n  - 안쪽 항목\n    > - 인용 속 항목\n\n  바깥 항목의 글\n\n     ~~~js\n     run()\n     ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 3 to false, 5 to false, 8 to true, 11 to false),
                ),
                arguments(
                    "목록 표시 바로 뒤의 인용이 끝나면 그 항목에서 연 울타리로 본다",
                    "- > 인용\n\n    ~~~js\n    run()\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 4 to true, 7 to false),
                ),
                arguments(
                    "항목 내용보다 덜 들여 쓴 글로 목록이 끝나면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "10. 항목\n\n  문단\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "덜 들여 쓴 글로 두 겹 목록이 모두 끝나면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "10. 바깥 항목\n\n    - 안쪽 항목\n\n   문단\n\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false, 9 to false),
                ),
                arguments(
                    "덜 들여 쓴 글이 바깥 항목에 속하면 울타리의 들여쓰기는 바깥 항목 내용에서 잰다",
                    "- 바깥 항목\n  1. 안쪽 항목\n\n    바깥 항목의 글\n\n      ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 4 to false, 6 to false, 8 to false),
                ),
                arguments(
                    "인용 안에서 덜 들여 쓴 글로 목록이 끝나면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "> 10. 항목\n>\n>   문단\n>\n>     ~~~\n>\n> 뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "목록 밖에서 네 칸 들여 쓴 목록 표시는 울타리의 기준 칸을 바꾸지 않는다",
                    "문단\n\n    - 코드\n\n      ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "항목 내용보다 네 칸 더 들여 쓴 목록 표시는 울타리의 기준 칸을 바꾸지 않는다",
                    "- 항목\n\n      - 코드\n\n        ~~~\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "빈 줄 없이 나온 제목이 목록을 끝내면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n## 제목\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 4 to false, 6 to false),
                ),
                arguments(
                    "빈 줄 없이 나온 구분선이 목록을 끝내면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n***\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 4 to false, 6 to false),
                ),
                arguments(
                    "목록 표시처럼 보이는 구분선이 목록을 끝내면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n* * *\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 4 to false, 6 to false),
                ),
                arguments(
                    "빈 줄 없이 나온 인용이 목록을 끝내면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "- 항목\n> 인용\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 4 to false, 6 to false),
                ),
                arguments(
                    "빈 줄 없이 나온 제목이 안쪽 항목만 끝내면 울타리의 들여쓰기는 바깥 항목 내용에서 잰다",
                    "- 바깥 항목\n  1. 안쪽 항목\n  ## 제목\n\n      ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "항목에 속한 제목 뒤에 덜 들여 쓴 글은 빈 줄이 없어도 목록을 끝낸다",
                    "- 항목\n  ## 제목\n문단\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false, 7 to false),
                ),
                arguments(
                    "목록 표시 뒤가 다섯 칸 비면 울타리 표시는 코드를 열지 않는다",
                    "-     ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false),
                ),
                arguments(
                    "목록 표시 뒤가 네 칸 비면 항목에서 연 울타리로 본다",
                    "-    ~~~js\n     run()\n     ~~~\n\n뒤 문단",
                    listOf(2 to true, 5 to false),
                ),
                arguments(
                    "목록 표시 뒤가 다섯 칸 비면 항목 내용은 표시 한 칸 뒤에서 시작한다",
                    "-     코드\n\n      ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "목록 표시 뒤가 다섯 칸 비면 그 뒤의 인용 표시도 코드로 본다",
                    "-     > ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false),
                ),
                arguments(
                    "글이 없는 목록 표시 다음 줄에서 시작한 항목의 울타리로 본다",
                    "-\n  글\n\n    ~~~js\n    run()\n    ~~~\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 5 to true, 8 to false),
                ),
                arguments(
                    "글이 없는 목록 표시 뒤에 빈 줄이 나오면 네 칸 들여 쓴 울타리 표시는 코드를 열지 않는다",
                    "-\n\n    ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 3 to false, 5 to false),
                ),
                arguments(
                    "문단 바로 뒤에 글이 없는 목록 표시는 울타리의 기준 칸을 바꾸지 않는다",
                    "- 바깥 항목\n  -\n    글\n\n      ~~~mermaid\n\n뒤 문단",
                    listOf(1 to false, 2 to false, 3 to false, 5 to false, 7 to false),
                ),
            )
    }
}
