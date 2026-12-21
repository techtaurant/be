package com.techtaurant.mainserver.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "읽음 처리된 알림 목록 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MarkNotificationsReadResponse {
    @Schema(description = "이번 요청으로 읽음 처리된 알림 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<NotificationListItemResponse> notifications;
}
