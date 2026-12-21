package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.user.entity.User;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class FollowNotificationListItemRenderStrategy implements NotificationListItemRenderStrategy {
    private final NotificationPayloadService notificationPayloadService;
    private final NotificationPayloadResourceResolver notificationPayloadResourceResolver;

    @Getter
    private final NotificationType type = NotificationType.FOLLOW;

    @Override
    public Map<UUID, NotificationListItemResponse> render(List<NotificationListItemRenderCommand> commands) {
        if (commands.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, List<NotificationArgument>> normalizedArgumentsByNotificationId = new LinkedHashMap<>();
        for (NotificationListItemRenderCommand command : commands) {
            UUID notificationId = Objects.requireNonNull(
                    command.getRecipient().getNotification().getId());
            normalizedArgumentsByNotificationId.put(
                    notificationId,
                    normalizeArguments(
                            command.getArguments(),
                            Objects.requireNonNull(
                                    command.getRecipient().getRecipientUser().getId())));
        }
        List<UUID> actorUserIds = normalizedArgumentsByNotificationId.values().stream()
                .map(arguments ->
                        NotificationListItemRenderStrategy.findTargetId(arguments, NotificationTargetType.USER))
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, User> actorsById = notificationPayloadResourceResolver.findUsersById(actorUserIds);
        Map<UUID, String> actorProfileImageUrlByUserId =
                notificationPayloadResourceResolver.resolveActorProfileImageUrlByUserId(actorsById);

        Map<UUID, NotificationListItemResponse> listItemsByNotificationId = new LinkedHashMap<>();
        for (NotificationListItemRenderCommand command : commands) {
            NotificationRecipient recipient = command.getRecipient();
            UUID notificationId =
                    Objects.requireNonNull(recipient.getNotification().getId());
            List<NotificationArgument> arguments = normalizedArgumentsByNotificationId.get(notificationId);
            if (arguments == null) {
                throw new NoSuchElementException("Key " + notificationId + " is missing in the map.");
            }
            UUID actorUserId = NotificationListItemRenderStrategy.findTargetId(arguments, NotificationTargetType.USER);
            User actor = actorUserId == null ? null : actorsById.get(actorUserId);
            NotificationPayloadService.NotificationPayloadMedia media =
                    NotificationPayloadService.NotificationPayloadMedia.builder()
                            .url(notificationPayloadResourceResolver.resolveActorProfileImageUrl(
                                    actor, actorProfileImageUrlByUserId))
                            .build();

            listItemsByNotificationId.put(
                    notificationId,
                    NotificationListItemResponse.from(
                            recipient,
                            notificationPayloadService.buildPayload(
                                    "notification.payload.follow", List.of(actor == null ? "" : actor.getName())),
                            notificationPayloadService.resolveThumbnailUrl(media),
                            arguments));
        }
        return listItemsByNotificationId;
    }

    private List<NotificationArgument> normalizeArguments(List<NotificationArgument> arguments, UUID recipientUserId) {
        return arguments.stream()
                .filter(argument -> !(argument.getTargetType() == NotificationTargetType.USER
                        && argument.getTargetId().equals(recipientUserId)))
                .toList();
    }
}
