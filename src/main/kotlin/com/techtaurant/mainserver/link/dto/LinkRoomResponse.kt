package com.techtaurant.mainserver.link.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "링크에 연결된 방")
data class LinkRoomResponse(
    @field:Schema(description = "방 ID")
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL")
    val name: String,
)
