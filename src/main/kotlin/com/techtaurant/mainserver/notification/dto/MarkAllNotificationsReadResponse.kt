package com.techtaurant.mainserver.notification.dto

import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant

@Schema(description = "알림 모두 읽음 처리 응답")
data class MarkAllNotificationsReadResponse(
    @field:Schema(description = "이번 요청으로 읽음 처리된 알림의 읽음 시각. 안읽은 알림이 없었으면 요청 시각")
    val readAt: Instant,
)
