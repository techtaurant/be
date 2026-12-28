package com.techtaurant.mainserver.room.dto

import com.techtaurant.mainserver.room.entity.Room
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "방 응답")
data class RoomResponse(
    @field:Schema(description = "방 ID")
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL")
    val name: String,
    @field:Schema(description = "방 소개 (쓴 적이 없으면 null)", nullable = true)
    val description: String?,
    @field:Schema(description = "지금 참여 중인 사람 수 (나간 사람은 세지 않음)", example = "3")
    val memberCount: Long,
) {
    companion object {
        fun from(
            room: Room,
            memberCount: Long,
        ): RoomResponse =
            RoomResponse(
                id = room.id,
                name = room.name,
                description = room.description,
                memberCount = memberCount,
            )
    }
}
