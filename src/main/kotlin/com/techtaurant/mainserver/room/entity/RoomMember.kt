package com.techtaurant.mainserver.room.entity

import com.techtaurant.mainserver.common.base.EntityBase
import java.time.Instant
import java.util.UUID

class RoomMember(
    val tagId: UUID,
    val userId: UUID,
    val joinedAt: Instant?,
    val lastReadAt: Instant,
) : EntityBase()
