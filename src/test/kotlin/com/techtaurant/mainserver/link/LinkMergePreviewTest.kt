package com.techtaurant.mainserver.link

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import kotlin.io.path.writeText

@DisplayName("링크 합치기 확인 파일 실행")
class LinkMergePreviewTest {
    @Test
    @DisplayName("파일 경로로 실행하면 주소를 노출하지 않고 표준 출력에 합계와 확인할 링크 ID를 쓴다")
    fun main_exportedFile_printsOnlyCountsAndFlaggedIds(
        @TempDir directory: Path,
    ) {
        // Given
        val first = "00000000-0000-0000-0000-000000000001"
        val second = "00000000-0000-0000-0000-000000000002"
        val json =
            """
            [
              {"id":"$second","url":"https://example.com/a#secret","canonical_url":null,"company_ids":[]},
              {"id":"$first","url":"https://example.com/b","canonical_url":"https://example.com/a","company_ids":[]}
            ]
            """.trimIndent()

        // When
        val report = runLinkMergePreview(directory, json)

        // Then
        assertThat(report).isEqualTo(
            """
            전체 링크 2개, 중복 묶음 1개, 지워질 링크 1개
            # 뒤가 다른 묶음 1개, 회사가 둘 이상인 묶음 0개, 둘 다인 묶음 0개
            # 뒤가 다름 $first, $second
            """.trimIndent(),
        )
    }
}

internal fun runLinkMergePreview(
    directory: Path,
    json: String,
): String {
    val file = directory.resolve("links.json")
    file.writeText(json)
    val stdout = System.out
    val output = ByteArrayOutputStream()
    try {
        System.setOut(PrintStream(output, true, Charsets.UTF_8))
        main(arrayOf(file.toString()))
    } finally {
        System.setOut(stdout)
    }
    return output.toString(Charsets.UTF_8).trimEnd()
}
