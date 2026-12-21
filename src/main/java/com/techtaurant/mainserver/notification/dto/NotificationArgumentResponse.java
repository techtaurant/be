package com.techtaurant.mainserver.notification.dto;

import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "알림 메시지 인자 정보")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationArgumentResponse {
    @Schema(description = "알림 인자 타입", example = "USER", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    NotificationTargetType targetType;

    @Schema(description = "알림 인자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID targetId;

    public static NotificationArgumentResponse from(NotificationArgument argument) {
        return NotificationArgumentResponse.builder()
                .targetType(argument.getTargetType())
                .targetId(argument.getTargetId())
                .build();
    }
}
