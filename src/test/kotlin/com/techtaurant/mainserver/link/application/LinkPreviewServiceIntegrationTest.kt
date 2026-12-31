package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.config.LINK_PREVIEW_TASK_EXECUTOR
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus.COMPLETED
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus.FAILED
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus.PENDING
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicReference

@DisplayName("링크 미리보기 자동 채우기")
class LinkPreviewServiceIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var service: LinkPreviewService

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var transactions: TransactionTemplate

    @Autowired
    @Qualifier(LINK_PREVIEW_TASK_EXECUTOR)
    private lateinit var previewExecutor: ThreadPoolTaskExecutor

    private val url = "https://example.com/post"
    private val page = html("""<title>글 제목</title><meta name="description" content="글 설명">""")

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("트랜잭션 밖에서 원문을 읽어 미리보기를 채우고 제목이 없으면 등록한 제목을 유지한다")
    fun fillPreview_pendingLink_completesWithAvailableText(hasTitle: Boolean) {
        // Given
        val id = pendingLink()
        var inTransaction: Boolean? = null
        `when`(pageFetcher.fetch(url)).thenAnswer {
            inTransaction = isActualTransactionActive()
            if (hasTitle) page else html("""<meta name="description" content="글 설명">""")
        }

        // When
        service.fillPreview(id)
        service.fillPreview(id)

        // Then
        val link = savedLink(id)
        assertThat(link.previewStatus).isEqualTo(COMPLETED)
        assertThat(link.title).isEqualTo(if (hasTitle) "글 제목" else "등록 제목")
        assertThat(link.summary).isEqualTo("글 설명")
        assertThat(inTransaction).isEqualTo(false)
        verify(pageFetcher).fetch(url)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    @DisplayName("영구 실패이거나 제목과 설명이 모두 없으면 한 번에 실패하고 등록한 제목을 유지한다")
    fun fillPreview_permanentFailureOrEmptyPage_failsOnce(permanentFailure: Boolean) {
        // Given
        val id = pendingLink()
        `when`(pageFetcher.fetch(url)).thenReturn(if (permanentFailure) PermanentFailure("거절") else html("<p>본문</p>"))

        // When
        service.fillPreview(id)

        // Then
        val link = savedLink(id)
        assertThat(link.previewStatus).isEqualTo(FAILED)
        assertThat(link.title).isEqualTo("등록 제목")
        verify(pageFetcher).fetch(url)
    }

    @Test
    @DisplayName("제목과 설명에서 NUL을 지운 뒤 미리보기를 저장하고 완료한다")
    fun fillPreview_nullCharacters_savesCleanedTitleAndSummary() {
        // Given
        val id = pendingLink()
        val body = """<meta property="og:title" content="글&#0;제목"><meta property="og:description" content="글&#0;설명">"""
        `when`(pageFetcher.fetch(url)).thenReturn(html(body))

        // When
        service.fillPreview(id)

        // Then
        val link = savedLink(id)
        assertThat(link.title).isEqualTo("글제목")
        assertThat(link.summary).isEqualTo("글설명")
        assertThat(link.previewStatus).isEqualTo(COMPLETED)
    }

    @Test
    @DisplayName("일시 실패는 1분 안에 다시 요청하지 않고 세 번째 실패 뒤에는 더 요청하지 않는다")
    fun fillPreview_temporaryFailures_stopsAfterThreeAttempts() {
        // Given
        val id = pendingLink()
        `when`(pageFetcher.fetch(url)).thenReturn(TemporaryFailure("시간 초과"))

        // When
        val states =
            List(3) {
                service.fillPreview(id)
                service.fillPreview(id)
                expireAttempt(id)
                savedLink(id).previewStatus
            }
        service.fillPreview(id)

        // Then
        assertThat(states).containsExactly(PENDING, PENDING, FAILED)
        verify(pageFetcher, times(3)).fetch(url)
        assertThat(jdbc.queryForObject("SELECT preview_attempt_count FROM links WHERE id = ?", Int::class.java, id)).isEqualTo(3)
    }

    @Test
    @DisplayName("예약 작업은 한 번도 요청하지 않은 대기 중인 링크도 채운다")
    fun retry_unattemptedLink_completesPreview() {
        // Given
        val id = pendingLink()
        val unattempted = "SELECT preview_attempted_at_utc IS NULL AND preview_attempt_count = 0 FROM links WHERE id = ?"
        assertThat(jdbc.queryForObject(unattempted, Boolean::class.java, id)).isTrue()
        `when`(pageFetcher.fetch(url)).thenReturn(page)

        // When
        LinkPreviewRetryScheduler(service).retry()

        // Then
        await().atMost(5, SECONDS).untilAsserted { assertThat(savedLink(id).previewStatus).isEqualTo(COMPLETED) }
        assertThat(savedLink(id).title).isEqualTo("글 제목")
        verify(pageFetcher).fetch(url)
    }

    @Test
    @DisplayName("예약 작업은 미리보기 전용 실행기의 스레드에서 원문을 요청한다")
    fun retry_dueLink_fetchesOnPreviewExecutor() {
        // Given
        val id = pendingLink()
        expireAttempt(id)
        val schedulerThread = Thread.currentThread()
        val fetchThread = AtomicReference<Thread>()
        `when`(pageFetcher.fetch(url)).thenAnswer {
            fetchThread.set(Thread.currentThread())
            page
        }

        // When
        LinkPreviewRetryScheduler(service).retry()

        // Then
        await().atMost(5, SECONDS).until { savedLink(id).previewStatus == COMPLETED }
        assertThat(fetchThread.get()).isNotSameAs(schedulerThread)
        assertThat(fetchThread.get().name).startsWith(previewExecutor.threadNamePrefix)
    }

    @Test
    @DisplayName("예약 작업은 1분이 지난 링크만 다시 채우고 세 번째 시도가 중단된 링크는 요청 없이 실패로 바꾼다")
    fun retry_pendingLinks_fetchesOnlyDueLinkAndFailsExhaustedLink() {
        // Given
        val (exhausted, recent, due) = listOf("$url/exhausted", "$url/recent", url).map(::pendingLink)
        val attempt = "UPDATE links SET preview_attempt_count = ?, preview_attempted_at_utc = now() - ? * interval '1 minute' WHERE id = ?"
        jdbc.update(attempt, 3, 2, exhausted)
        jdbc.update(attempt, 1, 0, recent)
        jdbc.update(attempt, 1, 2, due)
        `when`(pageFetcher.fetch(url)).thenReturn(page)

        // When
        LinkPreviewRetryScheduler(service).retry()

        // Then
        assertThat(savedLink(exhausted).previewStatus).isEqualTo(FAILED)
        await().atMost(5, SECONDS).until { savedLink(due).previewStatus == COMPLETED }
        assertThat(savedLink(due).title).isEqualTo("글 제목")
        assertThat(savedLink(recent).previewStatus).isEqualTo(PENDING)
        verify(pageFetcher).fetch(url)
        verifyNoMoreInteractions(pageFetcher)
    }

    @Test
    @DisplayName("같은 링크를 두 스레드가 동시에 채워도 외부 요청은 한 번만 한다")
    fun fillPreview_concurrentCalls_fetchesOnce() {
        // Given
        val id = pendingLink()
        val fetching = CompletableFuture<Unit>()
        val release = CompletableFuture<Unit>()
        `when`(pageFetcher.fetch(url)).thenAnswer {
            if (fetching.complete(Unit)) release.get(10, SECONDS)
            page
        }

        // When
        val first = CompletableFuture.runAsync { service.fillPreview(id) }
        try {
            CompletableFuture.anyOf(fetching, first).get(5, SECONDS)
            assertThat(fetching.isDone).isTrue()
            service.fillPreview(id)
        } finally {
            release.complete(Unit)
            first.get(5, SECONDS)
        }

        // Then
        verify(pageFetcher).fetch(url)
        assertThat(savedLink(id).previewStatus).isEqualTo(COMPLETED)
    }

    @Test
    @DisplayName("원문을 가져오는 중 링크가 지워지면 오류 없이 끝난다")
    fun fillPreview_deletedDuringFetch_leavesLinkDeleted() {
        // Given
        val id = pendingLink()
        `when`(pageFetcher.fetch(url)).thenAnswer {
            jdbc.update("DELETE FROM links WHERE id = ?", id)
            page
        }

        // When
        service.fillPreview(id)

        // Then
        verify(pageFetcher).fetch(url)
        assertThat(links.existsById(id)).isFalse()
    }

    @Test
    @DisplayName("트랜잭션이 취소되면 요청하지 않고 커밋된 링크만 한 번 요청한다")
    fun requestPreviewAfterCommit_rolledBackAndCommitted_fetchesOnlyCommitted() {
        // Given
        val id = pendingLink()
        val cancelled = pendingLink("$url/cancelled")
        `when`(pageFetcher.fetch(url)).thenReturn(page)

        // When
        transactions.executeWithoutResult {
            service.requestPreviewAfterCommit(cancelled)
            it.setRollbackOnly()
        }
        transactions.executeWithoutResult {
            service.requestPreviewAfterCommit(id)
            verifyNoInteractions(pageFetcher)
        }

        // Then
        await().atMost(5, SECONDS).until { savedLink(id).previewStatus == COMPLETED }
        verify(pageFetcher).fetch(url)
        verifyNoMoreInteractions(pageFetcher)
        assertThat(savedLink(cancelled).previewStatus).isEqualTo(PENDING)
    }

    private fun pendingLink(address: String = url): UUID = links.save(Link("등록 제목", address, "", previewStatus = PENDING)).id!!

    private fun savedLink(id: UUID) = links.findById(id).orElseThrow()

    private fun html(body: String) = Success(body.toByteArray(), "UTF-8", url)

    private fun expireAttempt(id: UUID) {
        jdbc.update("UPDATE links SET preview_attempted_at_utc = now() - interval '2 minutes' WHERE id = ?", id)
    }
}
