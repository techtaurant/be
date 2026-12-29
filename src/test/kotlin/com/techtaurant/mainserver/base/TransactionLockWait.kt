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
