package com.techtaurant.mainserver.notification.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.application.CommentLikeLogService;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository;
import com.techtaurant.mainserver.post.application.PostLikeLogService;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 좋아요 알림 동시성 통합 테스트
 *
 * 같은 사용자가 같은 대상에 대해 DISLIKE → LIKE 전이를 동시에 요청(따닥)해도
 * PESSIMISTIC_WRITE 행 잠금으로 전이가 직렬화되어 좋아요 알림이 한 번만 생성되는지 검증합니다.
 */
@DisplayName("좋아요 알림 동시성 통합 테스트")
class LikeNotificationConcurrencyTest extends IntegrationTest {
    @Autowired
    private PostLikeLogService postLikeLogService;

    @Autowired
    private CommentLikeLogService commentLikeLogService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    private User author;
    private User liker;
    private Post testPost;
    private Comment testComment;

    @BeforeEach
    void setUpTestData() {
        author = saveUser("작성자");
        liker = saveUser("좋아요사용자");

        Category category = categoryRepository.save(Category.builder()
                .user(author)
                .name("테스트카테고리")
                .path("테스트카테고리")
                .depth(1)
                .build());

        testPost = postRepository.save(Post.builder()
                .title("테스트 게시물")
                .content("테스트 게시물 내용입니다")
                .author(author)
                .category(category)
                .build());

        testComment = commentRepository.save(Comment.builder()
                .content("테스트 댓글입니다")
                .post(testPost)
                .author(author)
                .parent(null)
                .depth(0)
                .build());
    }

    @Test
    @DisplayName("동시 게시물 좋아요 전이는 POST_LIKE 알림을 한 번만 생성한다")
    void concurrentPostLikeTransition_createsSinglePostLikeNotification() throws Exception {
        // Given - 싫어요로 좋아요 로그가 이미 존재
        postLikeLogService.recordLike(
                Objects.requireNonNull(testPost.getId()), Objects.requireNonNull(liker.getId()), LikeStatus.DISLIKE);

        // When - 동시에 좋아요 전이(따닥)
        runConcurrently(() -> postLikeLogService.recordLike(
                Objects.requireNonNull(testPost.getId()), Objects.requireNonNull(liker.getId()), LikeStatus.LIKE));

        // Then - 작성자에게 POST_LIKE 알림 1건만 생성
        List<Notification> notifications = notificationRepository.findAllByTypeAndActorAndTarget(
                NotificationType.POST_LIKE,
                Objects.requireNonNull(liker.getId()),
                NotificationTargetType.POST,
                Objects.requireNonNull(testPost.getId()));
        assertThat(notifications).hasSize(1);
    }

    @Test
    @DisplayName("동시 댓글 좋아요 전이는 COMMENT_LIKE 알림을 한 번만 생성한다")
    void concurrentCommentLikeTransition_createsSingleCommentLikeNotification() throws Exception {
        // Given - 싫어요로 좋아요 로그가 이미 존재
        commentLikeLogService.recordLike(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(liker.getId()), LikeStatus.DISLIKE);

        // When - 동시에 좋아요 전이(따닥)
        runConcurrently(() -> commentLikeLogService.recordLike(
                Objects.requireNonNull(testComment.getId()), Objects.requireNonNull(liker.getId()), LikeStatus.LIKE));

        // Then - 작성자에게 COMMENT_LIKE 알림 1건만 생성
        List<Notification> notifications = notificationRepository.findAllByTypeAndActorAndTarget(
                NotificationType.COMMENT_LIKE,
                Objects.requireNonNull(liker.getId()),
                NotificationTargetType.COMMENT,
                Objects.requireNonNull(testComment.getId()));
        assertThat(notifications).hasSize(1);
    }

    private User saveUser(String name) {
        return userRepository.saveAndFlush(User.builder()
                .name(name)
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());
    }

    private void runConcurrently(Runnable operation) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();

        for (int i = 0; i < 2; i++) {
            executor.execute(() -> {
                try {
                    ready.countDown();
                    start.await();
                    operation.run();
                } catch (Throwable throwable) {
                    failures.add(throwable);
                } finally {
                    done.countDown();
                }
            });
        }

        try {
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(failures).isEmpty();
        } finally {
            executor.shutdownNow();
        }
    }
}
