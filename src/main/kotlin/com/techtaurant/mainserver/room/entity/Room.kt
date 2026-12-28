package com.techtaurant.mainserver.room.entity

import java.util.UUID

data class Room(
    val id: UUID,
    val name: String,
    val description: String?,
)
