package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.config.LINK_PREVIEW_TASK_EXECUTOR
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus.COMPLETED
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus.PENDING
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit.HOURS
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.time.TimeSource

@DisplayName("글에서 참고할 링크 등록")
class LinkWriteServiceIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var writer: LinkWriteService

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var transactions: TransactionTemplate

    @Autowired
    @Qualifier(LINK_PREVIEW_TASK_EXECUTOR)
    private lateinit var executor: ThreadPoolTaskExecutor

    private val authorId by lazy { users.saveTestUser().id!! }
    private val rooms by lazy { listOf(tags.saveTestRoom().id!!, tags.saveTestRoom("Java").id!!) }
    private val url = "https://example.com/post"
    private val submitted get() = executor.threadPoolExecutor.taskCount

    @Test
    @DisplayName("새 링크를 두 방에 연결하고 메시지 없이 커밋한 뒤 미리보기를 한 번 요청한다")
    fun findOrCreateLink_newLinkInTwoRooms_fetchesOnceAfterCommit() {
        // Given
        val path = "docs/%EA%B8%80" + "a".repeat(200)
        val address = "https://www.example.com/$path?lang=ko"
        val before = preparePreview(address)

        // When
        val id =
            transactions.execute {
                val timeout = lockTimeout()
                val saved = writer.findOrCreateLink("$address&utm_source=feed", authorId, rooms + rooms.first())
                assertThat(lockTimeout()).isEqualTo(timeout)
                val link = links.findById(saved).orElseThrow()
                assertThat(link.title).isEqualTo("글" + "a".repeat(199))
                assertThat(link.url).isEqualTo(address)
                assertThat(link.canonicalUrl).isEqualTo("https://example.com/$path?lang=ko")
                assertThat(link.registrantUserId).isEqualTo(authorId)
                assertThat(link.previewStatus).isEqualTo(PENDING)
                assertThat(submitted).isEqualTo(before)
                verifyNoInteractions(pageFetcher)
                saved
            }!!

        // Then
        assertThat(links.findAll().map { it.id }).containsExactly(id)
        assertThat(roomIds(id)).containsExactlyInAnyOrderElementsOf(rooms)
        assertThat(messageIds()).isEmpty()
        assertPreview(id, address, before)
    }

    @Test
    @DisplayName("호출한 트랜잭션을 취소하면 링크와 방 연결이 남지 않고 미리보기를 예약하지 않는다")
    fun findOrCreateLink_rollback_discardsLinkRoomsAndPreview() {
        // Given
        val userId = authorId
        val selectedRooms = rooms
        val before = submitted

        // When
        transactions.executeWithoutResult {
            val id = writer.findOrCreateLink(url, userId, selectedRooms)
            assertThat(roomIds(id)).containsExactlyInAnyOrderElementsOf(rooms)
            it.setRollbackOnly()
        }

        // Then
        assertThat(links.findAll()).isEmpty()
        assertThat(jdbc.queryForList("SELECT link_id FROM link_tags")).isEmpty()
        assertThat(submitted).isEqualTo(before)
        verifyNoInteractions(pageFetcher)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("수집한 링크의 정규 주소가 비어 있으면 채우고 등록자와 방은 바꾸지 않는다")
    fun findOrCreateLink_collectedLink_preservesRegistrantAndRooms(hasCanonicalUrl: Boolean) {
        // Given
        val collected = links.save(Link("수집", url, "", canonicalUrl = url.takeIf { hasCanonicalUrl }))
        val before = submitted
        val address = if (hasCanonicalUrl) "https://www.example.com/post?utm_source=test" else url

        // When
        val id =
            transactions.execute {
                val timeout = lockTimeout()
                writer.findOrCreateLink(address, authorId, rooms).also { assertThat(lockTimeout()).isEqualTo(timeout) }
            }

        // Then
        assertThat(id).isEqualTo(collected.id)
        val saved = links.findAll().single()
        assertThat(saved.canonicalUrl).isEqualTo(url)
        assertThat(saved.registrantUserId).isNull()
        assertThat(roomIds(saved.id!!)).isEmpty()
        assertThat(submitted).isEqualTo(before)
        verifyNoInteractions(pageFetcher)
    }

    @Test
    @DisplayName("두 사람이 같은 정규 주소를 동시에 등록해도 먼저 저장한 링크와 방을 함께 쓰고 미리보기는 한 번만 요청한다")
    fun findOrCreateLink_concurrentRegistrations_returnsFirstLink() {
        // Given
        val otherId = users.saveTestUser().id!!
        val selectedRooms = rooms
        val before = preparePreview(url)

        // When
        val (first, second) =
            transactions.execute {
                val id = writer.findOrCreateLink(url, authorId, selectedRooms.take(1))
                val request =
                    CompletableFuture.supplyAsync {
                        writer.findOrCreateLink("https://www.example.com/post", otherId, selectedRooms.takeLast(1))
                    }
                jdbc.awaitRequestWaitingForThisTransaction(request)
                assertThat(request.isDone).isFalse()
                id to request
            }!!

        // Then
        assertThat(second.get(8, SECONDS)).isEqualTo(first)
        assertThat(links.findAll().single().registrantUserId).isEqualTo(authorId)
        assertThat(roomIds(first)).containsExactly(rooms.first())
        assertThat(messageIds()).isEmpty()
        assertPreview(first, url, before)
    }

    @Test
    @DisplayName("같은 정규 주소가 커밋되지 않으면 약 3초 뒤 등록을 거절한다")
    fun findOrCreateLink_uncommittedCanonicalUrl_rejectsAfterThreeSeconds() {
        // Given
        val userId = authorId
        val before = submitted

        // When
        transactions.executeWithoutResult {
            links.save(Link("수집", "https://www.example.com/post", "", canonicalUrl = url))
            val error =
                CompletableFuture.supplyAsync {
                    val start = TimeSource.Monotonic.markNow()
                    val failure = assertThrows<ApiException> { writer.findOrCreateLink(url, userId, emptyList()) }
                    failure to start.elapsedNow().inWholeMilliseconds
                }.get(8, SECONDS)
            it.setRollbackOnly()

            // Then
            assertError(error.first, 409, 5003)
            assertThat(error.second).isBetween(2500L, 5000L)
        }
        assertThat(links.findAll()).isEmpty()
        assertThat(submitted).isEqualTo(before)
        verifyNoInteractions(pageFetcher)
    }

    @Test
    @DisplayName("최근 24시간 동안 내가 등록한 링크가 50개가 되면 새 주소만 거절하고 기존 링크는 돌려준다")
    fun findOrCreateLink_fiftyRecentLinks_rejectsOnlyNewLinks() {
        // Given
        val recent = Instant.now().minus(23, HOURS)
        repeat(49) { links.save(Link("글", "$url/$it", "", createdAt = recent, registrantUserId = authorId)) }
        links.save(Link("이전", "$url/old", "", createdAt = recent.minus(2, HOURS), registrantUserId = authorId))
        links.save(Link("다른 사람", "$url/other", "", registrantUserId = users.saveTestUser().id!!))
        val address = "https://example.com"
        val before = preparePreview(address)

        // When
        val id = writer.findOrCreateLink(address, authorId, emptyList())
        val failure = assertThrows<ApiException> { writer.findOrCreateLink(url, authorId, rooms) }
        val existing = writer.findOrCreateLink("https://www.example.com/?utm_source=test", authorId, rooms)

        // Then
        assertError(failure, 429, 6012)
        assertThat(existing).isEqualTo(id)
        assertThat(links.findById(id).orElseThrow().title).isEqualTo("example.com")
        assertThat(roomIds(id)).isEmpty()
        assertThat(links.findByUrl(url)).isNull()
        assertPreview(id, address, before)
    }

    @Test
    @DisplayName("정규 주소가 짧아도 여는 주소가 2048자를 넘으면 등록하지 않는다")
    fun findOrCreateLink_longOpeningUrl_rejectsWithoutSaving() {
        // Given
        val address = "$url#" + "a".repeat(2048)
        val before = submitted

        // When
        val failure = assertThrows<ApiException> { writer.findOrCreateLink(address, authorId, emptyList()) }

        // Then
        assertError(failure, 400, 6011)
        assertThat(links.findAll()).isEmpty()
        assertThat(submitted).isEqualTo(before)
    }

    @ParameterizedTest
    @ValueSource(strings = ["https://192.0.2.1/post", "https://example.internal/post"])
    @DisplayName("등록할 수 없는 호스트는 링크를 저장하지 않고 거절한다")
    fun findOrCreateLink_invalidHost_rejectsWithoutSaving(address: String) {
        // Given
        val before = submitted

        // When
        val failure = assertThrows<ApiException> { writer.findOrCreateLink(address, authorId, rooms) }

        // Then
        assertError(failure, 400, 6011)
        assertNoRegistration(before)
    }

    @Test
    @DisplayName("탈퇴한 사용자의 요청은 링크를 저장하지 않고 거절한다")
    fun findOrCreateLink_withdrawnUser_rejectsWithoutSaving() {
        // Given
        val user = users.saveTestUser()
        val id = user.id!!
        users.delete(user)
        val before = submitted

        // When
        val failure = assertThrows<ApiException> { writer.findOrCreateLink(url, id, rooms) }

        // Then
        assertError(failure, 404, 1002)
        assertNoRegistration(before)
    }

    private fun assertNoRegistration(before: Long) {
        assertThat(links.findAll()).isEmpty()
        assertThat(jdbc.queryForList("SELECT link_id FROM link_tags")).isEmpty()
        assertThat(submitted).isEqualTo(before)
        verifyNoInteractions(pageFetcher)
    }

    private fun preparePreview(address: String): Long {
        `when`(pageFetcher.fetch(address)).thenReturn(Success("<meta name='description' content='설명'>".toByteArray(), "UTF-8", address))
        return submitted
    }

    private fun assertPreview(
        id: UUID,
        address: String,
        before: Long,
    ) {
        await().atMost(5, SECONDS).until { executor.threadPoolExecutor.completedTaskCount >= before + 1 }
        assertThat(submitted).isEqualTo(before + 1)
        assertThat(links.findById(id).orElseThrow().previewStatus).isEqualTo(COMPLETED)
        verify(pageFetcher).fetch(address)
        verifyNoMoreInteractions(pageFetcher)
    }

    private fun assertError(
        error: ApiException,
        http: Int,
        status: Int,
    ) {
        assertThat(error.status.getHttpStatusCode()).isEqualTo(http)
        assertThat(error.status.getCustomStatusCode()).isEqualTo(status)
    }

    private fun lockTimeout() = jdbc.queryForObject("SHOW lock_timeout", String::class.java)

    private fun roomIds(id: UUID) = jdbc.queryForList("SELECT tag_id FROM link_tags WHERE link_id = ?", UUID::class.java, id)

    private fun messageIds() = jdbc.queryForList("SELECT id FROM messages", UUID::class.java)
}
