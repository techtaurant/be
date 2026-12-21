package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.user.entity.User;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class CommentReplyNotificationListItemRenderStrategy implements NotificationListItemRenderStrategy {
    private static final String MESSAGE_KEY = "notification.payload.comment-reply";

    private final NotificationPayloadService notificationPayloadService;
    private final NotificationPayloadResourceResolver notificationPayloadResourceResolver;

    @Getter
    private final NotificationType type = NotificationType.COMMENT_REPLY;

    @Override
    public Map<UUID, NotificationListItemResponse> render(List<NotificationListItemRenderCommand> commands) {
        if (commands.isEmpty()) {
            return Collections.emptyMap();
        }

        List<UUID> actorUserIds = commands.stream()
                .map(command -> NotificationListItemRenderStrategy.findTargetId(
                        command.getArguments(), NotificationTargetType.USER))
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, User> actorsById = notificationPayloadResourceResolver.findUsersById(actorUserIds);
        Map<UUID, String> actorProfileImageUrlByUserId =
                notificationPayloadResourceResolver.resolveActorProfileImageUrlByUserId(actorsById);

        List<UUID> postIds = commands.stream()
                .map(command -> NotificationListItemRenderStrategy.findTargetId(
                        command.getArguments(), NotificationTargetType.POST))
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, Post> postsById = notificationPayloadResourceResolver.findPostsById(postIds);

        Map<UUID, NotificationListItemResponse> listItemsByNotificationId = new LinkedHashMap<>();
        for (NotificationListItemRenderCommand command : commands) {
            NotificationRecipient recipient = command.getRecipient();
            UUID notificationId =
                    Objects.requireNonNull(recipient.getNotification().getId());
            UUID actorUserId = NotificationListItemRenderStrategy.findTargetId(
                    command.getArguments(), NotificationTargetType.USER);
            User actor = actorUserId == null ? null : actorsById.get(actorUserId);
            UUID postId = NotificationListItemRenderStrategy.findTargetId(
                    command.getArguments(), NotificationTargetType.POST);
            Post post = postId == null ? null : postsById.get(postId);
            NotificationPayloadService.NotificationPayloadMedia media =
                    createMedia(actor, actorProfileImageUrlByUserId);

            listItemsByNotificationId.put(
                    notificationId,
                    NotificationListItemResponse.from(
                            recipient,
                            notificationPayloadService.buildPayload(
                                    MESSAGE_KEY,
                                    List.of(actor == null ? "" : actor.getName(), post == null ? "" : post.getTitle())),
                            notificationPayloadService.resolveThumbnailUrl(media),
                            command.getArguments()));
        }
        return listItemsByNotificationId;
    }

    private NotificationPayloadService.NotificationPayloadMedia createMedia(
            User actor, Map<UUID, String> actorProfileImageUrlByUserId) {
        return NotificationPayloadService.NotificationPayloadMedia.builder()
                .url(notificationPayloadResourceResolver.resolveActorProfileImageUrl(
                        actor, actorProfileImageUrlByUserId))
                .build();
    }
}
