package com.techtaurant.mainserver.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "안읽은 알림 수 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationUnreadCountResponse {
    @Schema(description = "현재 로그인한 사용자의 안읽은 알림 수", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    long unreadCount;
}
