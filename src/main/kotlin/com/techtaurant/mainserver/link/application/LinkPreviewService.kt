package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.config.LINK_PREVIEW_TASK_EXECUTOR
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.TemporaryFailure
import com.techtaurant.mainserver.link.infrastructure.out.LinkPreviewAttempt
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionOperations
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.net.URI
import java.util.UUID

@Service
class LinkPreviewService(
    private val links: LinkRepository,
    private val fetcher: PublicWebPageFetcher,
    private val transactions: TransactionOperations,
    @Qualifier(LINK_PREVIEW_TASK_EXECUTOR) private val executor: TaskExecutor,
) {
    private val log = LoggerFactory.getLogger(LinkPreviewService::class.java)

    fun fillPreview(linkId: UUID) {
        check(!TransactionSynchronizationManager.isActualTransactionActive())
        val attempt = transactions.execute { links.claimPreview(linkId) } ?: return
        when (val result = fetcher.fetch(attempt.url)) {
            is Success -> savePreview(attempt, LinkPreviewParser.parse(result))
            is PermanentFailure -> handleFailure(attempt, "permanent")
            is TemporaryFailure -> handleFailure(attempt, "temporary", retryable = true)
        }
    }

    private fun savePreview(
        attempt: LinkPreviewAttempt,
        preview: LinkPreview,
    ) {
        if (preview.title == null && preview.summary.isEmpty()) {
            handleFailure(attempt, "empty")
            return
        }
        transactions.executeWithoutResult { links.completePreview(attempt, preview.title, preview.summary) }
    }

    private fun handleFailure(
        attempt: LinkPreviewAttempt,
        kind: String,
        retryable: Boolean = false,
    ) {
        val host = runCatching { URI(attempt.url).host }.getOrNull()
        log.info("linkId={} host={} failure={}", attempt.linkId, host, kind)
        if (!retryable || attempt.count >= LinkPreviewAttempt.MAX_ATTEMPTS) {
            transactions.executeWithoutResult { links.failPreview(attempt) }
        }
    }

    fun requestPreviewAfterCommit(linkId: UUID) {
        TransactionSynchronizationManager.registerSynchronization(
            object : TransactionSynchronization {
                override fun afterCommit() = submit(linkId)
            },
        )
    }

    fun retryPendingPreviews() {
        val due = transactions.execute { links.preparePreviewRetries(limit = 20) }.orEmpty()
        due.forEach(::submit)
    }

    private fun submit(linkId: UUID) {
        executor.execute {
            try {
                fillPreview(linkId)
            } catch (_: Exception) {
                log.warn("linkId={} failure=unexpected", linkId)
            }
        }
    }
}
