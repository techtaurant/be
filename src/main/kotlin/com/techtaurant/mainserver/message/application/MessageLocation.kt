package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.enums.MessageKind
import java.util.UUID

/** 메시지나 답글이 어느 대화에 있고, 그 대화가 어느 방, 글, 링크 화면에 보이는지다. */
data class MessageLocation(
    val rootMessageId: UUID,
    val kind: MessageKind,
    val authorId: UUID,
    val roomIds: List<UUID>,
    val postId: UUID?,
    val linkIds: Set<UUID>,
)
