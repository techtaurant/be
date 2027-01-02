package com.techtaurant.mainserver.agent.application

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.Ticker
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeUnit.SECONDS

class AgentRequestLimiter(private val ticker: Ticker) {
    private val slots = Semaphore(MAX_CONCURRENT_TOOLS)
    private val windows =
        Caffeine.newBuilder()
            .ticker(ticker)
            .expireAfterAccess(WINDOW_SECONDS, SECONDS)
            .build<UUID, Window>()

    fun acquireOrRetryAfterSeconds(
        token: AuthenticatedAgentToken,
        scope: AgentTokenScope,
    ): Int? {
        val read = scope == AgentTokenScope.READ
        var retryAfter: Int? = null
        windows.asMap().compute(token.accountUserId) { _, previous ->
            val now = ticker.read()
            val window = previous?.takeIf { now - it.startedAt < SECONDS.toNanos(WINDOW_SECONDS) } ?: Window(now)
            val atLimit = if (read) window.reads >= READ_LIMIT else window.writes >= WRITE_LIMIT
            when {
                atLimit -> {
                    retryAfter = (WINDOW_SECONDS - NANOSECONDS.toSeconds(now - window.startedAt)).toInt()
                    window
                }
                !slots.tryAcquire() -> {
                    retryAfter = 1
                    previous
                }
                read -> window.copy(reads = window.reads + 1)
                else -> window.copy(writes = window.writes + 1)
            }
        }
        return retryAfter
    }

    fun release() = slots.release()

    private data class Window(val startedAt: Long, val reads: Int = 0, val writes: Int = 0)

    private companion object {
        const val WINDOW_SECONDS = 60L
        const val READ_LIMIT = 60
        const val WRITE_LIMIT = 10
        const val MAX_CONCURRENT_TOOLS = 4
    }
}
