package com.techtaurant.mainserver.room.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class RoomStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 12001, "방을 찾을 수 없습니다"),
    ROOM_NAME_CHANGE_NOT_ALLOWED(HttpStatus.BAD_REQUEST.value(), 12002, "방 이름은 대소문자만 바꿀 수 있습니다"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
