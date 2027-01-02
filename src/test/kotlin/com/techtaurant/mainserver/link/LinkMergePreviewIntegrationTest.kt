package com.techtaurant.mainserver.link

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.entity.UserLink
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional
import java.nio.file.Path
import java.util.UUID

@DisplayName("배포 전 링크 중복 합치기 확인")
class LinkMergePreviewIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var userLinks: UserLinkRepository

    @TempDir lateinit var directory: Path
    private val mapper = jacksonObjectMapper()

    @Test
    @Transactional
    @DisplayName("정규 주소 열이 없어도 확인할 묶음의 이유와 링크 ID만 입력 순서와 무관하게 보여 준다")
    fun preview_withoutCanonicalUrlColumn_reportsRiskGroupsInStableOrder() {
        // Given
        val first = saveCompany("첫 회사")
        val second = saveCompany("둘째 회사")
        val reader = users.saveTestUser("독자")
        saveLink(1, "http://www.example.com/a/?utm_source=feed#top", first)
        saveLink(2, "https://example.com/a", first, reader)
        saveLink(3, "https://example.com/a/", canonicalUrl = "https://example.com/ignored")
        saveLink(4, "https://example.com/b#/one", first)
        saveLink(5, "https://example.com/b#/two", second)
        saveLink(6, "https://example.com/c#same", first, second)
        saveLink(7, "https://example.com/c/#same")
        saveLink(8, "https://example.com/d#same", first)
        saveLink(9, "https://example.com/d/#same", first, reader)
        saveLink(10, "https://example.com/unique", first, second)
        jdbc.execute("CREATE TEMP TABLE links ON COMMIT DROP AS SELECT id, url FROM public.links")

        // When
        val json = export("links-without-canonical-url.sql")
        val report = runLinkMergePreview(directory, json)
        val rows = mapper.readTree(json)

        // Then
        assertThat(rows.all { it.has("canonical_url") && it["canonical_url"].isNull }).isTrue()
        assertThat(rows.single { it["id"].asText() == linkId(3).toString() }["company_ids"].toString()).isEqualTo("[]")
        assertThat(report).isEqualTo(
            """
            전체 링크 10개, 중복 묶음 4개, 지워질 링크 5개
            # 뒤가 다른 묶음 2개, 회사가 둘 이상인 묶음 2개, 둘 다인 묶음 1개
            # 뒤가 다름 ${linkId(1)}, ${linkId(2)}, ${linkId(3)}
            둘 다 ${linkId(4)}, ${linkId(5)}
            회사가 둘 이상 ${linkId(6)}, ${linkId(7)}
            """.trimIndent(),
        )
        val reversed = mapper.writeValueAsString(rows.reversed())
        assertThat(runLinkMergePreview(directory, reversed)).isEqualTo(report)
    }

    @Test
    @DisplayName("저장된 정규 주소가 있으면 원래 주소가 다른 링크도 그 정규 주소로 묶는다")
    fun preview_withCanonicalUrl_groupsByStoredValue() {
        // Given
        val first = saveCompany("첫 회사")
        saveLink(1, "https://example.com/old#top", first, canonicalUrl = "https://example.com/new")
        saveLink(2, "https://example.com/new/", saveCompany("둘째 회사"))
        saveLink(3, "https://example.com/old")

        // When
        val json = export("links-with-canonical-url.sql")
        val report = runLinkMergePreview(directory, json)

        // Then
        val row = mapper.readTree(json).single { it["id"].asText() == linkId(1).toString() }
        assertThat(row["company_ids"].map { it.asText() }).containsExactly(first.id.toString())
        assertThat(report).isEqualTo(
            """
            전체 링크 3개, 중복 묶음 1개, 지워질 링크 1개
            # 뒤가 다른 묶음 1개, 회사가 둘 이상인 묶음 1개, 둘 다인 묶음 1개
            둘 다 ${linkId(1)}, ${linkId(2)}
            """.trimIndent(),
        )
    }

    private fun export(fileName: String): String {
        val sql = ClassPathResource(fileName)
        assertThat(sql.exists()).describedAs("내보내기 SQL %s", fileName).isTrue()
        return requireNotNull(jdbc.queryForObject(sql.getContentAsString(Charsets.UTF_8), String::class.java))
    }

    private fun linkId(number: Long) = UUID(0, number)

    private fun saveCompany(name: String) = users.save(users.saveTestUser(name).apply { role = UserRole.COMPANY })

    private fun saveLink(
        number: Long,
        url: String,
        vararg owners: User,
        canonicalUrl: String? = null,
    ) {
        val link = links.save(Link("글", url, "", canonicalUrl = canonicalUrl).apply { id = linkId(number) })
        owners.forEach { userLinks.save(UserLink(it, link)) }
    }
}
