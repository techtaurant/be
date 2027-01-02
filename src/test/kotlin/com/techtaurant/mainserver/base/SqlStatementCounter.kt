package com.techtaurant.mainserver.base

import org.jooq.ExecuteContext
import org.jooq.ExecuteListener
import org.jooq.ExecuteListenerProvider
import java.util.concurrent.ConcurrentLinkedQueue

class SqlStatementCounter : ExecuteListener, ExecuteListenerProvider {
    private val statements = ConcurrentLinkedQueue<String>()

    @Volatile
    private var testThread: Thread? = null

    override fun provide(): ExecuteListener = this

    override fun executeStart(ctx: ExecuteContext) {
        if (isTestOrRequestThread(Thread.currentThread())) {
            statements += ctx.sql().orEmpty()
        }
    }

    fun countStatements(block: () -> Unit): Int = collectStatements(block).size

    fun collectStatements(block: () -> Unit): List<String> {
        testThread = Thread.currentThread()
        statements.clear()
        block()
        return statements.toList()
    }

    // 예약 작업이 같은 때에 실행한 조회는 세지 않는다. http-nio는 Tomcat이 요청 스레드에 붙이는 이름이다.
    private fun isTestOrRequestThread(thread: Thread): Boolean = thread === testThread || thread.name.startsWith("http-nio")
}
