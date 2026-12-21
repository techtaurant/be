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
class FollowerPostNotificationListItemRenderStrategy implements NotificationListItemRenderStrategy {
    private static final String MESSAGE_KEY = "notification.payload.follower-post";

    private final NotificationPayloadService notificationPayloadService;
    private final NotificationPayloadResourceResolver notificationPayloadResourceResolver;

    @Getter
    private final NotificationType type = NotificationType.FOLLOWER_POST;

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

        List<UUID> postIds = commands.stream()
                .map(command -> NotificationListItemRenderStrategy.findTargetId(
                        command.getArguments(), NotificationTargetType.POST))
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, Post> postsById = notificationPayloadResourceResolver.findPostsById(postIds);
        Map<UUID, String> postThumbnailUrlByPostId =
                notificationPayloadResourceResolver.resolvePostThumbnailUrlByPostId(postsById);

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
            NotificationPayloadService.NotificationPayloadMedia media = createMedia(post, postThumbnailUrlByPostId);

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
            Post post, Map<UUID, String> postThumbnailUrlByPostId) {
        UUID postId = post == null ? null : post.getId();
        String postThumbnailUrl = postId == null ? null : postThumbnailUrlByPostId.get(postId);
        return NotificationPayloadService.NotificationPayloadMedia.builder()
                .url(
                        postThumbnailUrl != null
                                ? postThumbnailUrl
                                : notificationPayloadResourceResolver.defaultPostThumbnailUrl())
                .build();
    }
}
