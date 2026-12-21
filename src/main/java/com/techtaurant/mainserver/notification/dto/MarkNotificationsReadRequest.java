package com.techtaurant.mainserver.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "알림 읽음 처리 요청")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MarkNotificationsReadRequest {
    @NotEmpty(message = "읽음 처리할 알림 ID는 최소 1개 이상이어야 합니다")
    @Schema(description = "읽음 처리할 알림 ID 목록", required = true, requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<UUID> notificationIds;
}
