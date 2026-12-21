package com.techtaurant.mainserver.notification.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@ActiveProfiles("test")
class NotificationWriteServiceTest extends IntegrationTest {
    @Autowired
    private NotificationWriteService notificationWriteService;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationArgumentRepository notificationArgumentRepository;

    @Autowired
    private NotificationRecipientRepository notificationRecipientRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    private User actorUser;
    private User recipientUser;
    private User secondRecipientUser;
    private Post post;
    private Comment comment;

    @BeforeEach
    void setUpTestData() {
        actorUser = createUser("actor");
        recipientUser = createUser("recipient");
        secondRecipientUser = createUser("recipient-second");
        post = createPost(actorUser);
        comment = createComment(post, recipientUser, null);
    }

    @Test
    @DisplayName("게시물 댓글 알림 생성 시 payload는 저장하지 않고 argument와 recipient만 저장한다")
    void createPostCommentNotification_savesNotificationGraph() {
        UUID notificationId = notificationWriteService.createPostCommentNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()),
                Objects.requireNonNull(comment.getId()),
                Locale.KOREAN);

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);
        List<NotificationRecipient> savedRecipients =
                notificationRecipientRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.POST_COMMENT);
        assertThat(memberPropertyNames(savedNotification.getClass())).doesNotContain("payloadHtml");
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactlyInAnyOrder(
                        tuple(NotificationTargetType.USER, actorUser.getId()),
                        tuple(NotificationTargetType.POST, post.getId()),
                        tuple(NotificationTargetType.COMMENT, comment.getId()));
        assertThat(savedRecipients)
                .singleElement()
                .extracting("recipientUser.id")
                .isEqualTo(recipientUser.getId());
    }

    @Test
    @DisplayName("대댓글 알림 생성 시 COMMENT_REPLY 타입으로 저장된다")
    void createCommentReplyNotification_savesReplyNotification() {
        Comment replyComment = createComment(post, actorUser, comment);

        UUID notificationId = notificationWriteService.createCommentReplyNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()),
                Objects.requireNonNull(replyComment.getId()),
                Locale.ENGLISH);

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.COMMENT_REPLY);
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactlyInAnyOrder(
                        tuple(NotificationTargetType.USER, actorUser.getId()),
                        tuple(NotificationTargetType.POST, post.getId()),
                        tuple(NotificationTargetType.COMMENT, replyComment.getId()));
    }

    @Test
    @DisplayName("팔로잉 게시물 알림 생성 시 recipient는 중복 없이 저장된다")
    void createFollowerPostNotification_deduplicatesRecipients() {
        UUID notificationId = notificationWriteService.createFollowerPostNotification(
                Objects.requireNonNull(actorUser.getId()),
                List.of(
                        Objects.requireNonNull(recipientUser.getId()),
                        Objects.requireNonNull(secondRecipientUser.getId()),
                        Objects.requireNonNull(recipientUser.getId())),
                Objects.requireNonNull(post.getId()),
                Locale.ENGLISH);

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);
        List<NotificationRecipient> savedRecipients =
                notificationRecipientRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.FOLLOWER_POST);
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactlyInAnyOrder(
                        tuple(NotificationTargetType.USER, actorUser.getId()),
                        tuple(NotificationTargetType.POST, post.getId()));
        assertThat(savedRecipients).hasSize(2);
        assertThat(savedRecipients.stream()
                        .map(savedRecipient -> savedRecipient.getRecipientUser().getId())
                        .toList())
                .containsExactly(recipientUser.getId(), secondRecipientUser.getId());
    }

    @Test
    @DisplayName("팔로우 알림 생성 시 actor user argument만 저장된다")
    void createFollowNotification_savesActorArgumentOnly() {
        UUID notificationId = notificationWriteService.createFollowNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Locale.KOREAN);

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);
        List<NotificationRecipient> savedRecipients =
                notificationRecipientRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.FOLLOW);
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactly(tuple(NotificationTargetType.USER, actorUser.getId()));
        assertThat(savedRecipients)
                .singleElement()
                .extracting("recipientUser.id")
                .isEqualTo(recipientUser.getId());
    }

    @Test
    @DisplayName("게시물 좋아요 알림 생성 시 POST_LIKE 타입으로 actor와 post argument가 저장된다")
    void createPostLikeNotification_savesPostLikeNotification() {
        UUID notificationId = notificationWriteService.createPostLikeNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()));

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);
        List<NotificationRecipient> savedRecipients =
                notificationRecipientRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.POST_LIKE);
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactlyInAnyOrder(
                        tuple(NotificationTargetType.USER, actorUser.getId()),
                        tuple(NotificationTargetType.POST, post.getId()));
        assertThat(savedRecipients)
                .singleElement()
                .extracting("recipientUser.id")
                .isEqualTo(recipientUser.getId());
    }

    @Test
    @DisplayName("댓글 좋아요 알림 생성 시 COMMENT_LIKE 타입으로 actor, post, comment argument가 저장된다")
    void createCommentLikeNotification_savesCommentLikeNotification() {
        UUID notificationId = notificationWriteService.createCommentLikeNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()),
                Objects.requireNonNull(comment.getId()));

        Notification savedNotification =
                notificationRepository.findById(notificationId).orElseThrow();
        List<NotificationArgument> savedArguments =
                notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId);

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.COMMENT_LIKE);
        assertThat(savedArguments)
                .extracting("targetType", "targetId")
                .containsExactlyInAnyOrder(
                        tuple(NotificationTargetType.USER, actorUser.getId()),
                        tuple(NotificationTargetType.POST, post.getId()),
                        tuple(NotificationTargetType.COMMENT, comment.getId()));
    }

    @Test
    @DisplayName("게시물 좋아요 알림 삭제 시 동일 actor·post 알림만 제거되고 다른 actor 알림은 유지된다")
    void deletePostLikeNotification_removesOnlyMatchingNotification() {
        UUID targetNotificationId = notificationWriteService.createPostLikeNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()));
        UUID otherNotificationId = notificationWriteService.createPostLikeNotification(
                Objects.requireNonNull(secondRecipientUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()));

        notificationWriteService.deletePostLikeNotification(
                Objects.requireNonNull(actorUser.getId()), Objects.requireNonNull(post.getId()));

        assertThat(notificationRepository.findById(targetNotificationId)).isEmpty();
        assertThat(notificationRepository.findById(otherNotificationId)).isPresent();
    }

    @Test
    @DisplayName("댓글 좋아요 알림 삭제 시 동일 actor·comment 알림이 제거된다")
    void deleteCommentLikeNotification_removesMatchingNotification() {
        UUID notificationId = notificationWriteService.createCommentLikeNotification(
                Objects.requireNonNull(actorUser.getId()),
                Objects.requireNonNull(recipientUser.getId()),
                Objects.requireNonNull(post.getId()),
                Objects.requireNonNull(comment.getId()));

        notificationWriteService.deleteCommentLikeNotification(
                Objects.requireNonNull(actorUser.getId()), Objects.requireNonNull(comment.getId()));

        assertThat(notificationRepository.findById(notificationId)).isEmpty();
        assertThat(notificationArgumentRepository.findAllByNotificationIdOrderByCreatedAtAsc(notificationId))
                .isEmpty();
    }

    private User createUser(String prefix) {
        String uniqueSuffix = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .name(prefix + "-" + uniqueSuffix)
                .email(prefix + "-" + uniqueSuffix + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(prefix + "-id-" + uniqueSuffix)
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/" + prefix + "-" + uniqueSuffix + ".jpg")
                .build());
    }

    private Post createPost(User author) {
        return postRepository.save(Post.builder()
                .title("알림 테스트 게시물")
                .content("<p>본문</p>")
                .author(author)
                .build());
    }

    private Comment createComment(Post post, User author, Comment parent) {
        return commentRepository.save(Comment.builder()
                .content("<p>댓글</p>")
                .post(post)
                .author(author)
                .parent(parent)
                .depth(parent == null ? 0 : 1)
                .build());
    }

    private Tuple tuple(NotificationTargetType targetType, UUID targetId) {
        return Tuple.tuple(targetType, targetId);
    }

    // Kotlin의 memberProperties처럼 클래스와 모든 상위 클래스에 선언된 프로퍼티(필드) 이름을 모은다.
    private static List<String> memberPropertyNames(Class<?> type) {
        List<String> propertyNames = new ArrayList<>();
        for (Class<?> declaringType = type; declaringType != null; declaringType = declaringType.getSuperclass()) {
            for (Field field : declaringType.getDeclaredFields()) {
                propertyNames.add(field.getName());
            }
        }
        return propertyNames;
    }
}
