package com.techtaurant.mainserver.series.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class SeriesStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    SERIES_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 10001, "시리즈를 찾을 수 없습니다"),
    CANNOT_MODIFY_OTHERS_SERIES(HttpStatus.FORBIDDEN.value(), 10002, "다른 사용자의 시리즈를 수정할 수 없습니다"),
    SERIES_POST_NOT_ALLOWED(HttpStatus.FORBIDDEN.value(), 10003, "이 시리즈에 담을 수 없는 글입니다"),
    SERIES_POST_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 10004, "시리즈에 담긴 글이 아닙니다"),
    SERIES_POST_ORDER_MISMATCH(HttpStatus.CONFLICT.value(), 10005, "시리즈에 담긴 글 목록이 바뀌었습니다. 다시 불러온 뒤 시도해 주세요"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
