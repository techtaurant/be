package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.application.TagWriteService
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("기존 링크 정규 주소 채우기 통합 테스트")
class LinkCanonicalUrlBackfillIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var service: LinkCanonicalUrlBackfillService

    @Autowired private lateinit var linkRepository: LinkRepository

    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var linkSaveService: LinkSaveService

    @Autowired private lateinit var linkReadLogService: LinkReadLogService

    @Autowired private lateinit var tagWriteService: TagWriteService

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var transactionTemplate: TransactionTemplate

    @Autowired private lateinit var sqlStatementCounter: SqlStatementCounter

    private val firstUrl = "https://www.example.com/a"
    private val secondUrl = "https://example.com/a/"
    private val canonicalUrl = "https://example.com/a"

    @Test
    @DisplayName("www와 끝 슬래시만 다른 링크는 먼저 저장한 링크에 정규 주소를 채워 남긴다")
    fun backfill_equivalentUrls_keepsFirstLink() {
        // Given
        val first = saveLink(firstUrl)
        saveLink(secondUrl)

        // When
        service.backfill()

        // Then
        val links = linkRepository.findAll()
        assertThat(links.map { it.id }).containsExactly(first)
        assertThat(links.single().url).isEqualTo(firstUrl)
        assertThat(links.single().canonicalUrl).isEqualTo(canonicalUrl)
    }

    @Test
    @DisplayName("둘 다 저장한 사용자와 나중 링크만 저장한 사용자에게 각각 저장 한 건이 남는다")
    fun backfill_overlappingSaves_keepsOneSavePerUser() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val both = userRepository.saveTestUser().id!!
        val laterOnly = userRepository.saveTestUser().id!!
        linkSaveService.save(first, both)
        linkSaveService.save(second, both)
        linkSaveService.save(second, laterOnly)

        // When
        service.backfill()

        // Then
        val saves = jdbc.queryForList("SELECT user_id, link_id FROM user_links")
        assertThat(saves.map { it["user_id"] to it["link_id"] }).containsExactlyInAnyOrder(both to first, laterOnly to first)
    }

    @Test
    @DisplayName("먼저 저장한 링크의 좋아요보다 늦게 갱신한 싫어요만 남고 좋아요 수는 -1이다")
    fun backfill_laterDislike_keepsDislikeAndRecounts() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val user = userRepository.saveTestUser().id!!
        jdbc.update(
            """
            INSERT INTO link_like_log (id, link_id, user_id, is_liked, created_at_utc, updated_at_utc)
            VALUES (gen_random_uuid(), ?, ?, true, '2025-01-02', '2025-01-02'),
                   (gen_random_uuid(), ?, ?, false, '2025-01-01', '2025-01-03')
            """.trimIndent(),
            first,
            user,
            second,
            user,
        )
        jdbc.update("UPDATE links SET like_count = CASE WHEN id = ? THEN 1 ELSE -1 END", first)

        // When
        service.backfill()

        // Then
        val likes = jdbc.queryForList("SELECT link_id, user_id, is_liked FROM link_like_log")
        assertThat(likes).hasSize(1)
        assertThat(likes.single()).containsEntry("link_id", first).containsEntry("user_id", user).containsEntry("is_liked", false)
        assertThat(linkRepository.findById(first).orElseThrow().likeCount).isEqualTo(-1L)
    }

    @Test
    @DisplayName("태그가 합쳐서 12개면 먼저 저장한 링크의 태그를 모두 포함해 10개로 조회된다")
    fun backfill_twelveTags_keepsFirstTagsWithinLimit() {
        // Given
        val firstTags = (7..12).map { "tag$it" }
        val first = saveLink(firstUrl, firstTags)
        saveLink(secondUrl, (1..6).map { "tag$it" })

        // When
        service.backfill()

        // Then
        val link = linkRepository.findByIdWithTags(first)!!
        assertThat(link.tags.map { it.name }).hasSize(10).containsAll(firstTags)
        assertThat(linkRepository.findByUrl(secondUrl)).isNull()
    }

    @Test
    @DisplayName("같은 날의 통계는 더하고 열람 기록과 누적 조회 수는 모두 남긴다")
    fun backfill_sameDay_addsStatsAndMovesViews() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        jdbc.update(
            """
            INSERT INTO link_daily_stats (id, link_id, stat_date, view_count, like_count, save_count)
            VALUES (gen_random_uuid(), ?, '2025-01-01', 2, 2, 2), (gen_random_uuid(), ?, '2025-01-01', 3, 3, 3)
            """.trimIndent(),
            first,
            second,
        )
        jdbc.update("UPDATE links SET view_count = CASE WHEN id = ? THEN 12 ELSE 13 END", first)
        jdbc.update("INSERT INTO link_view_log (id, link_id) VALUES (gen_random_uuid(), ?), (gen_random_uuid(), ?)", first, second)
        val views = jdbc.queryForList("SELECT id FROM link_view_log", UUID::class.java)

        // When
        service.backfill()

        // Then
        val stats = jdbc.queryForList("SELECT link_id, view_count, like_count, save_count FROM link_daily_stats")
        assertThat(stats).hasSize(1)
        assertThat(stats.single()).containsEntry("link_id", first).containsEntry("view_count", 5L)
            .containsEntry("like_count", 5L).containsEntry("save_count", 5L)
        assertThat(jdbc.queryForList("SELECT id FROM link_view_log WHERE link_id = ?", UUID::class.java, first))
            .containsExactlyInAnyOrderElementsOf(views)
        assertThat(linkRepository.findById(first).orElseThrow().viewCount).isEqualTo(25L)
    }

    @Test
    @DisplayName("정규 주소가 같은 링크 세 개를 하나로 합친다")
    fun backfill_threeEquivalentUrls_keepsOneLink() {
        // Given
        val first = saveLink(firstUrl)
        saveLink(secondUrl)
        saveLink("http://example.com/a?utm_source=feed")

        // When
        service.backfill()

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(first to canonicalUrl))
    }

    @Test
    @DisplayName("두 번째 링크만 갱신에 실패해도 앞뒤 링크의 주소는 채워진다")
    fun backfill_middleUpdateFails_fillsOtherLinks() {
        // Given
        val first = saveLink(firstUrl)
        val middle = saveLink("https://example.com/b")
        val last = saveLink("https://example.com/c")
        jdbc.execute("ALTER TABLE links ADD CONSTRAINT reject_middle_url CHECK (canonical_url <> 'https://example.com/b')")

        // When
        try {
            service.backfill()
        } finally {
            jdbc.execute("ALTER TABLE links DROP CONSTRAINT reject_middle_url")
        }

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(first to canonicalUrl, middle to null, last to "https://example.com/c"))
    }

    @Test
    @DisplayName("잠긴 링크는 기다리지 않고 건너뛰고 잠금이 풀린 다음 실행에서 채운다")
    fun backfill_lockedLink_skipsUntilNextRun() {
        // Given
        val locked = saveLink(firstUrl)
        val next = saveLink("https://example.com/b")

        // When
        transactionTemplate.executeWithoutResult {
            jdbc.queryForList("SELECT id FROM links WHERE id = ? FOR UPDATE", locked)
            val run = CompletableFuture.runAsync { service.backfill() }
            jdbc.awaitRequestWaitingForThisTransaction(run)
            assertThat(run.isDone).isTrue()
            run.join()
            assertThat(canonicalUrls()).isEqualTo(mapOf(locked to null, next to "https://example.com/b"))
        }
        service.backfill()

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(locked to canonicalUrl, next to "https://example.com/b"))
    }

    @Test
    @DisplayName("같은 정규 주소의 커밋을 기다리지 않고 다음 링크를 채운 뒤 재실행하면 커밋된 링크에 합친다")
    fun backfill_uncommittedCanonicalUrl_continuesAndMergesOnRetry() {
        // Given
        val old = saveLink(firstUrl)
        val next = saveLink("https://example.com/b")

        // When
        val registered =
            transactionTemplate.execute {
                val id = linkRepository.save(Link("새 링크", secondUrl, "", canonicalUrl = canonicalUrl)).id!!
                CompletableFuture.runAsync { service.backfill() }.get(2, TimeUnit.SECONDS)
                assertThat(canonicalUrls()).isEqualTo(mapOf(old to null, next to "https://example.com/b", id to canonicalUrl))
                id
            }!!
        service.backfill()

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(registered to canonicalUrl, next to "https://example.com/b"))
    }

    @Test
    @DisplayName("모두 채운 뒤 다시 실행하면 한 번만 조회하고 어떤 행도 바꾸지 않는다")
    fun backfill_alreadyFilled_leavesRowsUnchanged() {
        // Given
        val first = saveLink(firstUrl)
        saveLink(secondUrl)
        service.backfill()
        val before = jdbc.queryForList("SELECT id, xmin::text FROM links")

        // When
        val statements = sqlStatementCounter.countStatements { service.backfill() }

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(first to canonicalUrl))
        assertThat(jdbc.queryForList("SELECT id, xmin::text FROM links")).isEqualTo(before)
        assertThat(statements).isEqualTo(1)
    }

    @Test
    @DisplayName("중복 링크를 가리킨 메시지는 삭제 표시된 것까지 모두 남은 링크를 가리킨다")
    fun backfill_linkMessages_movesActiveAndDeletedMessages() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val author = userRepository.saveTestUser()
        val active = jdbc.insertTestMessage(author)
        val deleted = jdbc.insertTestMessage(author, deletedAt = Instant.now())
        jdbc.update("UPDATE messages SET kind = 'LINK', link_id = ? WHERE id IN (?, ?)", second, active, deleted)

        // When
        service.backfill()

        // Then
        val messages = jdbc.queryForList("SELECT id, deleted_at_utc FROM messages WHERE link_id = ?", first)
        assertThat(messages.map { it["id"] to (it["deleted_at_utc"] != null) }).containsExactlyInAnyOrder(active to false, deleted to true)
        assertThat(linkRepository.existsById(second)).isFalse()
    }

    @Test
    @DisplayName("중복 링크 삭제에 실패하면 저장과 좋아요 기록이 원래 링크에 그대로 남는다")
    fun backfill_duplicateDeleteFails_rollsBackSavesAndLikes() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val user = userRepository.saveTestUser().id!!
        linkSaveService.save(second, user)
        jdbc.update("INSERT INTO link_like_log (id, link_id, user_id) VALUES (gen_random_uuid(), ?, ?)", second, user)
        val saves = jdbc.queryForList("SELECT * FROM user_links")
        val likes = jdbc.queryForList("SELECT * FROM link_like_log")
        jdbc.execute("CREATE TABLE block_link_delete (link_id uuid REFERENCES links(id) ON DELETE RESTRICT)")

        // When
        try {
            jdbc.update("INSERT INTO block_link_delete VALUES (?)", second)
            service.backfill()
        } finally {
            jdbc.execute("DROP TABLE block_link_delete")
        }

        // Then
        assertThat(canonicalUrls()).isEqualTo(mapOf(first to canonicalUrl, second to null))
        assertThat(jdbc.queryForList("SELECT * FROM user_links")).isEqualTo(saves)
        assertThat(jdbc.queryForList("SELECT * FROM link_like_log")).isEqualTo(likes)
    }

    @Test
    @DisplayName("두 링크를 모두 읽으면 첫 기록을 유지하고 나중 링크만 읽으면 그 기록을 옮긴다")
    fun backfill_overlappingReads_keepsFirstAndMovesMissingReads() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val both = userRepository.saveTestUser().id!!
        val laterOnly = userRepository.saveTestUser().id!!
        linkReadLogService.toggleReadStatus(first, both, true)
        linkReadLogService.toggleReadStatus(second, both, true)
        linkReadLogService.toggleReadStatus(second, laterOnly, true)
        val kept = jdbc.queryForMap("SELECT * FROM link_read_log WHERE link_id = ?", first)
        val moved = jdbc.queryForMap("SELECT * FROM link_read_log WHERE user_id = ?", laterOnly)

        // When
        service.backfill()

        // Then
        val reads = jdbc.queryForList("SELECT * FROM link_read_log")
        assertThat(reads).hasSize(2).contains(kept)
        assertThat(reads.single { it["user_id"] == laterOnly }).containsEntry("id", moved["id"]).containsEntry("link_id", first)
    }

    @Test
    @DisplayName("먼저 저장한 링크의 좋아요가 더 늦게 갱신됐으면 좋아요만 남고 좋아요 수는 1이다")
    fun backfill_newerLikeOnFirstLink_keepsLikeAndRecounts() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        val user = userRepository.saveTestUser().id!!
        jdbc.update(
            """
            INSERT INTO link_like_log (id, link_id, user_id, is_liked, created_at_utc, updated_at_utc)
            VALUES (gen_random_uuid(), ?, ?, true, '2025-01-01', '2025-01-03'),
                   (gen_random_uuid(), ?, ?, false, '2025-01-02', '2025-01-02')
            """.trimIndent(),
            first,
            user,
            second,
            user,
        )

        // When
        service.backfill()

        // Then
        val likes = jdbc.queryForList("SELECT link_id, user_id, is_liked FROM link_like_log")
        assertThat(likes).hasSize(1)
        assertThat(likes.single()).containsEntry("link_id", first).containsEntry("user_id", user).containsEntry("is_liked", true)
        assertThat(linkRepository.findById(first).orElseThrow().likeCount).isEqualTo(1L)
    }

    @Test
    @DisplayName("나중 링크에만 있는 날짜의 조회·좋아요·저장 수가 그 날짜 그대로 옮겨진다")
    fun backfill_missingStatDate_movesDailyStats() {
        // Given
        val first = saveLink(firstUrl)
        val second = saveLink(secondUrl)
        jdbc.update(
            """
            INSERT INTO link_daily_stats (id, link_id, stat_date, view_count, like_count, save_count)
            VALUES (gen_random_uuid(), ?, '2025-01-01', 1, 1, 1), (gen_random_uuid(), ?, '2025-01-02', 7, -2, 3)
            """.trimIndent(),
            first,
            second,
        )

        // When
        service.backfill()

        // Then
        val stats =
            jdbc.queryForList(
                "SELECT link_id, view_count, like_count, save_count FROM link_daily_stats WHERE stat_date = '2025-01-02'",
            )
        assertThat(stats).hasSize(1)
        assertThat(stats.single()).containsEntry("link_id", first).containsEntry("view_count", 7L)
            .containsEntry("like_count", -2L).containsEntry("save_count", 3L)
    }

    @ParameterizedTest
    @CsvSource("'',나중 요약", "'   ',나중 요약", "기존 요약,기존 요약")
    @DisplayName("남길 링크의 요약이 비거나 공백뿐일 때만 나중 링크의 요약을 채운다")
    fun backfill_duplicateSummary_fillsOnlyBlankSummary(
        original: String,
        expected: String,
    ) {
        // Given
        val first = linkRepository.save(Link("먼저 저장", firstUrl, original)).id!!
        linkRepository.save(Link("나중 저장", secondUrl, "나중 요약"))

        // When
        service.backfill()

        // Then
        val link = linkRepository.findAll().single()
        assertThat(link.id).isEqualTo(first)
        assertThat(link.summary).isEqualTo(expected)
    }

    private fun saveLink(
        url: String,
        tagNames: List<String> = emptyList(),
    ): UUID {
        val tags = tagWriteService.resolveTags(tagNames, publisherId = null)
        return linkRepository.save(Link(url, url, "", tags.toMutableSet())).id!!
    }

    private fun canonicalUrls() = linkRepository.findAll().associate { it.id!! to it.canonicalUrl }
}
