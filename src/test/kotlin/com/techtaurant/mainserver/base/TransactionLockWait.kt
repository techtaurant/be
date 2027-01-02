package com.techtaurant.mainserver.base

import org.awaitility.Awaitility.await
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

// 이 트랜잭션이 쥔 잠금을 요청이 기다릴 때까지 기다린다. 잠금에 걸리지 않는 구현은 그냥 끝나므로 끝난 것도 확인한다.
fun JdbcTemplate.awaitRequestWaitingForThisTransaction(request: CompletableFuture<*>) {
    await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
        request.isDone ||
            queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                Boolean::class.java,
            ) == true
    }
}

// 요청이 모두 잠금을 기다리거나 끝날 때까지 기다린다. 이 트랜잭션이 아니라 앞 요청의 잠금을 기다리는 요청도 센다.
fun JdbcTemplate.awaitRequestsWaitingForLock(requests: List<CompletableFuture<*>>) {
    await().pollInSameThread().atMost(30, TimeUnit.SECONDS).until {
        val waitingCount = queryForObject("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted", Int::class.java)!!
        waitingCount + requests.count { it.isDone } >= requests.size
    }
}
