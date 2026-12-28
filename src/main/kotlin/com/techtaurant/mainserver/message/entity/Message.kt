package com.techtaurant.mainserver.message.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.message.enums.MessageKind
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

class Message(
    val kind: MessageKind,
    val authorId: UUID,
    val content: String,
    val continuedContents: List<String> = emptyList(),
    val parentMessageId: UUID? = null,
    val rootMessageId: UUID? = null,
    val postId: UUID? = null,
    val linkId: UUID? = null,
    val searchText: String = (listOf(content) + continuedContents).joinToString("\n"),
    val likeCount: Long = 0,
    val replyCount: Long = 0,
    val repostCount: Long = 0,
    val viewCount: Long = 0,
    val deletedAt: Instant? = null,
    // DB가 저장하는 자릿수까지만 담아, 저장하고 바로 준 응답과 다시 읽은 응답의 시각을 같게 한다.
    createdAt: Instant = Instant.now().truncatedTo(ChronoUnit.MICROS),
) : EntityBase(createdAt = createdAt)
