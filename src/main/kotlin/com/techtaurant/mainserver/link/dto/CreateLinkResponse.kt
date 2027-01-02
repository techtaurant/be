package com.techtaurant.mainserver.link.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "링크 등록 결과")
data class CreateLinkResponse(
    @field:Schema(description = "등록된 링크 요약")
    val link: LinkSummaryResponse,
    @field:Schema(description = "새로 작성한 메시지 ID. 이미 등록된 링크이면 null입니다", nullable = true)
    val messageId: UUID?,
    @field:Schema(description = "이미 등록된 주소이면 true")
    val isAlreadyRegistered: Boolean,
)
