package com.techtaurant.mainserver.message

import io.restassured.response.ValidatableResponse
import org.awaitility.Awaitility.await
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

// [lockingSql]을 커밋하지 않은 채 요청을 하나씩 보내 잠금을 기다리거나 끝난 것을 보고 다음 요청을 보낸다.
// 모두 보낸 뒤에 커밋해 요청끼리 반드시 겹치게 한다.
fun JdbcTemplate.requestWhileLocked(
    lockingSql: String,
    vararg requests: () -> ValidatableResponse,
): List<ValidatableResponse> {
    val sentRequests = mutableListOf<CompletableFuture<ValidatableResponse>>()
    TransactionTemplate(DataSourceTransactionManager(dataSource!!)).executeWithoutResult {
        execute(lockingSql)
        requests.forEach { request ->
            sentRequests += CompletableFuture.supplyAsync(request)
            await().pollInSameThread().atMost(30, TimeUnit.SECONDS).until {
                val waitingCount = queryForObject("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted", Int::class.java)!!
                waitingCount + sentRequests.count { it.isDone } >= sentRequests.size
            }
        }
    }
    return sentRequests.map { it.get(30, TimeUnit.SECONDS) }
}
