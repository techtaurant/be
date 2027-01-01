package com.techtaurant.mainserver.message.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class MessageStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 11001, "메시지를 찾을 수 없습니다"),
    MESSAGE_ALREADY_DELETED(HttpStatus.GONE.value(), 11002, "이미 삭제된 메시지입니다"),
    MESSAGE_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST.value(), 11004, "메시지 내용을 입력해 주세요"),
    MESSAGE_LINK_WITH_CONTINUED_CONTENTS(HttpStatus.BAD_REQUEST.value(), 11005, "링크를 붙인 메시지에는 문단을 이어 쓸 수 없습니다"),
    MESSAGE_ROOM_NOT_FOUND(HttpStatus.BAD_REQUEST.value(), 11006, "고른 방 가운데 없는 방이 있습니다"),
    MESSAGE_REPLY_NOT_REPOSTABLE(HttpStatus.BAD_REQUEST.value(), 11007, "답글은 리포스트할 수 없습니다"),
    MESSAGE_MENTION_NOT_ALLOWED(
        HttpStatus.BAD_REQUEST.value(),
        11008,
        "언급할 수 없는 사용자가 있어요. 해당 멘션을 지우고 다시 보내 주세요.",
    ),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
