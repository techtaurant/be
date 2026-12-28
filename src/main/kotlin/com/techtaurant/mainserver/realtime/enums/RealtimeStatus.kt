package com.techtaurant.mainserver.realtime.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class RealtimeStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    CONNECTION_LIMIT_EXCEEDED(HttpStatus.SERVICE_UNAVAILABLE.value(), 14001, "실시간 연결이 너무 많습니다. 잠시 후 다시 시도해 주세요"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
