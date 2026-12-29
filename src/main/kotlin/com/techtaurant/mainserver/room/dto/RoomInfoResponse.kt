package com.techtaurant.mainserver.room.dto

import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "방 정보 응답")
data class RoomInfoResponse(
    @field:Schema(description = "이 방의 태그가 붙은 링크 수", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    val linkCount: Long,
    @field:Schema(
        description = "이 방의 태그가 붙은 글 가운데 요청한 사람이 글 목록에서 볼 수 있는 글의 수",
        example = "3",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val postCount: Long,
    @field:Schema(
        description = "이 방에서 마지막으로 이야기한 시각이 최근인 순서의 사람. 30명까지이고 없으면 빈 배열입니다",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val recentParticipants: List<UserSummaryResponse>,
)
