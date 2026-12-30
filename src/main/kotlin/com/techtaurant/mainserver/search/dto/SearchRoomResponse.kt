package com.techtaurant.mainserver.search.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "방 검색 결과")
data class SearchRoomResponse(
    @field:Schema(description = "방 ID", example = "0197a1c0-646e-7109-94b5-6a313cc55af1", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "방 이름", example = "PostgreSQL", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(description = "방 소개. 검색어가 있으면 첫 일치의 앞 40자와 뒤 90자까지 보여 준다. 소개가 없으면 null", nullable = true)
    val excerpt: SearchExcerptResponse?,
    @field:Schema(description = "지금 참여 중인 사람 수", example = "1284", requiredMode = Schema.RequiredMode.REQUIRED)
    val memberCount: Long,
    @field:Schema(description = "지금 이 방 화면을 연 로그인 사용자 수", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
    val onlineCount: Int,
)
