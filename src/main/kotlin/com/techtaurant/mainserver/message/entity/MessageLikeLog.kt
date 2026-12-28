package com.techtaurant.mainserver.message.entity

import com.techtaurant.mainserver.common.base.EntityBase
import java.util.UUID

/** 한 사람이 한 메시지에 누른 추천이나 비추천. 취소하면 기록이 없다. [isLiked]가 false면 비추천이다. */
class MessageLikeLog(
    val messageId: UUID,
    val userId: UUID,
    val isLiked: Boolean,
) : EntityBase()
