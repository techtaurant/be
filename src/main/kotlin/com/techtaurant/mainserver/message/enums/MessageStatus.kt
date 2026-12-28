package com.techtaurant.mainserver.message.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class MessageStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    MESSAGE_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST.value(), 11004, "메시지 내용을 입력해 주세요"),
    MESSAGE_ROOM_NOT_FOUND(HttpStatus.BAD_REQUEST.value(), 11006, "고른 방 가운데 없는 방이 있습니다"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
