package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.jooq.tables.Links.Companion.LINKS
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import org.jooq.DSLContext
import org.jooq.impl.DSL.noCondition
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionOperations
import java.util.UUID

@Service
class LinkCanonicalUrlBackfillService(
    private val dsl: DSLContext,
    private val linkRepository: LinkRepository,
    private val linkMergeService: LinkMergeService,
    private val transactionOperations: TransactionOperations,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun backfill() {
        var lastId: UUID? = null
        var filled = 0
        var merged = 0
        for (batch in 1..MAX_BATCHES_PER_RUN) {
            val links =
                dsl.select(LINKS.ID, LINKS.URL).from(LINKS)
                    .where(LINKS.CANONICAL_URL.isNull)
                    .and(lastId?.let { LINKS.ID.gt(it) } ?: noCondition())
                    .orderBy(LINKS.ID).limit(BATCH_SIZE)
                    .fetch { it.value1()!! to it.value2()!! }

            for ((id, url) in links) {
                try {
                    when (transactionOperations.execute { processLink(id, url) }) {
                        Outcome.FILLED -> filled++
                        Outcome.MERGED -> {
                            merged++
                            log.info("Merged and deleted link id={} url={}", id, url)
                        }
                        else -> log.warn("Skipped canonical URL backfill for link id={}", id)
                    }
                } catch (exception: Exception) {
                    log.warn("Failed canonical URL backfill for link id={}", id, exception)
                }
            }
            if (links.size < BATCH_SIZE) break
            lastId = links.last().first
        }
        log.info("Link canonical URL backfill filled={} merged={}", filled, merged)
    }

    private fun processLink(
        id: UUID,
        url: String,
    ): Outcome {
        dsl.execute("SET LOCAL lock_timeout = '500ms'")
        val canonicalUrl = LinkUrlNormalizer.toCanonicalUrl(url)
        val keptId = dsl.select(LINKS.ID).from(LINKS).where(LINKS.CANONICAL_URL.eq(canonicalUrl)).fetchOne(LINKS.ID)
        val ids = listOfNotNull(id, keptId)
        val locked =
            dsl.select(LINKS.ID, LINKS.URL, LINKS.CANONICAL_URL).from(LINKS)
                .where(LINKS.ID.`in`(ids)).orderBy(LINKS.ID).forUpdate().skipLocked().fetchMap(LINKS.ID)
        val current = locked[id] ?: return Outcome.SKIPPED
        if (current[LINKS.URL] != url || current[LINKS.CANONICAL_URL] != null) return Outcome.SKIPPED
        if (keptId == null) {
            return if (linkRepository.fillCanonicalUrlIfAbsent(id, canonicalUrl)) Outcome.FILLED else Outcome.SKIPPED
        }
        if (locked[keptId]?.get(LINKS.CANONICAL_URL) != canonicalUrl) return Outcome.SKIPPED
        linkMergeService.merge(keptId, id)
        return Outcome.MERGED
    }

    private enum class Outcome { FILLED, MERGED, SKIPPED }

    private companion object {
        const val BATCH_SIZE = 100
        const val MAX_BATCHES_PER_RUN = 20
    }
}
