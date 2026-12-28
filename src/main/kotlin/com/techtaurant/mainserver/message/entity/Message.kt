package com.techtaurant.mainserver.message.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.message.enums.MessageKind
import java.time.Instant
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
    createdAt: Instant = Instant.now(),
) : EntityBase(createdAt = createdAt)
