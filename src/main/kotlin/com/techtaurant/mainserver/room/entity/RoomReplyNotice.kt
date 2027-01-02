package com.techtaurant.mainserver.room.entity

import com.techtaurant.mainserver.common.base.EntityBase
import java.time.Instant
import java.util.UUID

class RoomReplyNotice(
    val tagId: UUID,
    val replyMessageId: UUID,
    createdAt: Instant,
) : EntityBase(createdAt = createdAt)
