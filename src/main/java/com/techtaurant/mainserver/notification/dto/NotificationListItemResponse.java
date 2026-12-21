package com.techtaurant.mainserver.notification.dto;

import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Schema(description = "알림 목록 아이템")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class NotificationListItemResponse {
    @Schema(description = "알림 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    UUID id;

    @Schema(description = "알림 타입", example = "FOLLOW", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    NotificationType type;

    @Schema(description = "알림 HTML payload", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String payloadHtml;

    @Schema(description = "알림 썸네일 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    String thumbnailUrl;

    @Schema(description = "읽음 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean isRead;

    @Schema(description = "읽음 시각", nullable = true)
    Instant readAt;

    @Schema(description = "알림 생성 시각", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    Instant createdAt;

    @Schema(description = "알림 메시지 인자 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<NotificationArgumentResponse> arguments;

    public static NotificationListItemResponse from(
            NotificationRecipient recipient,
            String payloadHtml,
            String thumbnailUrl,
            List<NotificationArgument> arguments) {
        Notification notification = recipient.getNotification();

        return NotificationListItemResponse.builder()
                .id(Objects.requireNonNull(notification.getId()))
                .type(notification.getType())
                .payloadHtml(payloadHtml)
                .thumbnailUrl(thumbnailUrl)
                .isRead(recipient.getReadAt() != null)
                .readAt(recipient.getReadAt())
                .createdAt(recipient.getCreatedAt())
                .arguments(arguments.stream()
                        .sorted(Comparator.comparingInt((NotificationArgument argument) ->
                                        argument.getTargetType() == NotificationTargetType.USER ? 0 : 1)
                                .thenComparing(NotificationArgument::getCreatedAt)
                                .thenComparing(
                                        NotificationArgument::getId,
                                        Comparator.nullsFirst(Comparator.<UUID>naturalOrder())))
                        .map(NotificationArgumentResponse::from)
                        .toList())
                .build();
    }
}
