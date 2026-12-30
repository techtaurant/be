package com.techtaurant.mainserver.room.application

import java.util.UUID

data class RoomReadEvent(
    val userId: UUID,
    val roomId: UUID,
)
