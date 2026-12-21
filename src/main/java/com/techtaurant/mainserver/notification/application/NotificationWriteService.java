package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationStatus;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationWriteService {
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;

    @Transactional
    public UUID createPostCommentNotification(
            UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(List.of(recipientUserId));
        resolvePost(postId);

        resolveComment(commentId);

        return createNotification(
                NotificationType.POST_COMMENT,
                recipients,
                List.of(
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.USER)
                                .targetId(Objects.requireNonNull(actor.getId()))
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.POST)
                                .targetId(postId)
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.COMMENT)
                                .targetId(commentId)
                                .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createPostCommentNotification(UUID, UUID, UUID, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createPostCommentNotification(UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId) {
        return createPostCommentNotification(actorUserId, recipientUserId, postId, commentId, null);
    }

    @Transactional
    public UUID createCommentReplyNotification(
            UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(List.of(recipientUserId));
        resolvePost(postId);

        resolveComment(commentId);

        return createNotification(
                NotificationType.COMMENT_REPLY,
                recipients,
                List.of(
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.USER)
                                .targetId(Objects.requireNonNull(actor.getId()))
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.POST)
                                .targetId(postId)
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.COMMENT)
                                .targetId(commentId)
                                .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createCommentReplyNotification(UUID, UUID, UUID, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createCommentReplyNotification(UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId) {
        return createCommentReplyNotification(actorUserId, recipientUserId, postId, commentId, null);
    }

    @Transactional
    public UUID createFollowerPostNotification(
            UUID actorUserId, List<UUID> recipientUserIds, UUID postId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(recipientUserIds);
        resolvePost(postId);

        return createNotification(
                NotificationType.FOLLOWER_POST,
                recipients,
                List.of(
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.USER)
                                .targetId(Objects.requireNonNull(actor.getId()))
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.POST)
                                .targetId(postId)
                                .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createFollowerPostNotification(UUID, List, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createFollowerPostNotification(UUID actorUserId, List<UUID> recipientUserIds, UUID postId) {
        return createFollowerPostNotification(actorUserId, recipientUserIds, postId, null);
    }

    @Transactional
    public UUID createFollowNotification(UUID actorUserId, UUID recipientUserId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(List.of(recipientUserId));

        return createNotification(
                NotificationType.FOLLOW,
                recipients,
                List.of(NotificationArgumentSpec.builder()
                        .targetType(NotificationTargetType.USER)
                        .targetId(Objects.requireNonNull(actor.getId()))
                        .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createFollowNotification(UUID, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createFollowNotification(UUID actorUserId, UUID recipientUserId) {
        return createFollowNotification(actorUserId, recipientUserId, null);
    }

    @Transactional
    public UUID createPostLikeNotification(UUID actorUserId, UUID recipientUserId, UUID postId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(List.of(recipientUserId));
        resolvePost(postId);

        return createNotification(
                NotificationType.POST_LIKE,
                recipients,
                List.of(
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.USER)
                                .targetId(Objects.requireNonNull(actor.getId()))
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.POST)
                                .targetId(postId)
                                .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createPostLikeNotification(UUID, UUID, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createPostLikeNotification(UUID actorUserId, UUID recipientUserId, UUID postId) {
        return createPostLikeNotification(actorUserId, recipientUserId, postId, null);
    }

    @Transactional
    public UUID createCommentLikeNotification(
            UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId, Locale locale) {
        User actor = resolveActor(actorUserId);
        List<User> recipients = resolveRecipients(List.of(recipientUserId));
        resolvePost(postId);

        resolveComment(commentId);

        return createNotification(
                NotificationType.COMMENT_LIKE,
                recipients,
                List.of(
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.USER)
                                .targetId(Objects.requireNonNull(actor.getId()))
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.POST)
                                .targetId(postId)
                                .build(),
                        NotificationArgumentSpec.builder()
                                .targetType(NotificationTargetType.COMMENT)
                                .targetId(commentId)
                                .build()));
    }

    /**
     * locale을 기본값(null)으로 두고 {@link #createCommentLikeNotification(UUID, UUID, UUID, UUID, Locale)}를 수행합니다.
     * 같은 클래스 안의 위임 호출은 프록시를 거치지 않으므로, Kotlin 기본 인자 호출 때처럼 트랜잭션 안에서 실행되도록 이 메서드에도 {@code @Transactional}을 둡니다.
     */
    @Transactional
    public UUID createCommentLikeNotification(UUID actorUserId, UUID recipientUserId, UUID postId, UUID commentId) {
        return createCommentLikeNotification(actorUserId, recipientUserId, postId, commentId, null);
    }

    @Transactional
    public void deletePostLikeNotification(UUID actorUserId, UUID postId) {
        deleteLikeNotification(NotificationType.POST_LIKE, actorUserId, NotificationTargetType.POST, postId);
    }

    @Transactional
    public void deleteCommentLikeNotification(UUID actorUserId, UUID commentId) {
        deleteLikeNotification(NotificationType.COMMENT_LIKE, actorUserId, NotificationTargetType.COMMENT, commentId);
    }

    private void deleteLikeNotification(
            NotificationType type, UUID actorUserId, NotificationTargetType targetType, UUID targetId) {
        List<Notification> notifications =
                notificationRepository.findAllByTypeAndActorAndTarget(type, actorUserId, targetType, targetId);
        if (!notifications.isEmpty()) {
            notificationRepository.deleteAll(notifications);
        }
    }

    private UUID createNotification(
            NotificationType type, List<User> recipients, List<NotificationArgumentSpec> argumentSpecs) {
        if (argumentSpecs.isEmpty()) {
            throw new ApiException(NotificationStatus.NOTIFICATION_ARGUMENT_REQUIRED);
        }

        Notification notification = Notification.builder().type(type).build();

        for (NotificationArgumentSpec spec : new LinkedHashSet<>(argumentSpecs)) {
            notification.addArgument(NotificationArgument.builder()
                    .notification(notification)
                    .targetType(spec.getTargetType())
                    .targetId(spec.getTargetId())
                    .build());
        }

        Map<UUID, User> distinctRecipientsById = new LinkedHashMap<>();
        for (User recipient : recipients) {
            distinctRecipientsById.putIfAbsent(recipient.getId(), recipient);
        }
        for (User recipient : distinctRecipientsById.values()) {
            notification.addRecipient(NotificationRecipient.builder()
                    .notification(notification)
                    .recipientUser(recipient)
                    .build());
        }

        return Objects.requireNonNull(notificationRepository.save(notification).getId());
    }

    private User resolveActor(UUID actorUserId) {
        return userRepository.findById(actorUserId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));
    }

    private List<User> resolveRecipients(List<UUID> recipientUserIds) {
        List<UUID> distinctRecipientIds = new ArrayList<>(new LinkedHashSet<>(recipientUserIds));
        if (distinctRecipientIds.isEmpty()) {
            throw new ApiException(NotificationStatus.NOTIFICATION_RECIPIENT_REQUIRED);
        }

        List<User> recipients = userRepository.findAllById(distinctRecipientIds);
        if (recipients.size() != distinctRecipientIds.size()) {
            throw new ApiException(UserStatus.USER_NOT_FOUND);
        }

        Map<UUID, User> recipientsById = new LinkedHashMap<>();
        for (User recipient : recipients) {
            recipientsById.put(Objects.requireNonNull(recipient.getId()), recipient);
        }
        List<User> orderedRecipients = new ArrayList<>();
        for (UUID recipientId : distinctRecipientIds) {
            User recipient = recipientsById.get(recipientId);
            if (recipient == null) {
                throw new NoSuchElementException("Key " + recipientId + " is missing in the map.");
            }
            orderedRecipients.add(recipient);
        }
        return orderedRecipients;
    }

    private Post resolvePost(UUID postId) {
        return postRepository.findById(postId).orElseThrow(() -> new ApiException(PostStatus.POST_NOT_FOUND));
    }

    private Comment resolveComment(UUID commentId) {
        return commentRepository
                .findById(commentId)
                .orElseThrow(() -> new ApiException(CommentStatus.COMMENT_NOT_FOUND));
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class NotificationArgumentSpec {
        @NonNull
        NotificationTargetType targetType;

        @NonNull
        UUID targetId;
    }
}
