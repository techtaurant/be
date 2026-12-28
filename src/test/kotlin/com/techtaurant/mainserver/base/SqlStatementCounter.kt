package com.techtaurant.mainserver.base

import org.jooq.ExecuteContext
import org.jooq.ExecuteListener
import org.jooq.ExecuteListenerProvider
import java.util.concurrent.atomic.AtomicInteger

class SqlStatementCounter : ExecuteListener, ExecuteListenerProvider {
    private val statementCount = AtomicInteger()

    @Volatile
    private var testThread: Thread? = null

    override fun provide(): ExecuteListener = this

    override fun executeStart(ctx: ExecuteContext) {
        if (isTestOrRequestThread(Thread.currentThread())) {
            statementCount.incrementAndGet()
        }
    }

    fun countStatements(block: () -> Unit): Int {
        testThread = Thread.currentThread()
        statementCount.set(0)
        block()
        return statementCount.get()
    }

    // 예약 작업이 같은 때에 실행한 조회는 세지 않는다. http-nio는 Tomcat이 요청 스레드에 붙이는 이름이다.
    private fun isTestOrRequestThread(thread: Thread): Boolean = thread === testThread || thread.name.startsWith("http-nio")
}
