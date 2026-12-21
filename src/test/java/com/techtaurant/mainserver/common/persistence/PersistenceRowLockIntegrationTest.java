package com.techtaurant.mainserver.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@DisplayName("영속성 행 잠금 통합 테스트")
class PersistenceRowLockIntegrationTest extends IntegrationTest {
    @Autowired
    private PostRepository postRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("게시물 잠금 조회는 다른 트랜잭션의 같은 게시물 잠금 조회를 대기시킨다")
    void findPostByIdWithAuthorForUpdate_samePost_waitsForExistingLock() throws Exception {
        // given
        User author = createUser();
        UUID postId = Objects.requireNonNull(postRepository
                .save(Post.builder()
                        .title("잠금 대상 게시물")
                        .content("본문")
                        .author(author)
                        .status(PostStatusEnum.PUBLISHED)
                        .build())
                .getId());

        // when & then
        assertSecondTransactionTimesOutWhileLockIsHeld(() -> postRepository.findPostByIdWithAuthorForUpdate(postId));
    }

    @Test
    @DisplayName("첨부 잠금 조회는 다른 트랜잭션의 같은 첨부 잠금 조회를 대기시킨다")
    void findAllByIdForUpdate_sameAttachment_waitsForExistingLock() throws Exception {
        // given
        UUID attachmentId = Objects.requireNonNull(attachmentRepository
                .save(Attachment.builder()
                        .referenceId(null)
                        .referenceType(AttachmentReferenceType.POST)
                        .objectKey("tmp/" + UUID.randomUUID() + "/image.png")
                        .status(AttachmentStatus.TMP)
                        .originalFileName("image.png")
                        .contentType("image/png")
                        .fileSize(1024L)
                        .build())
                .getId());

        // when & then
        assertSecondTransactionTimesOutWhileLockIsHeld(
                () -> attachmentRepository.findAllByIdForUpdate(List.of(attachmentId)));
    }

    private void assertSecondTransactionTimesOutWhileLockIsHeld(Runnable lockAction) throws Exception {
        CountDownLatch lockAcquired = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> lockHolder =
                executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    lockAction.run();
                    lockAcquired.countDown();
                    if (!awaitReleaseSignal(releaseLock)) {
                        throw new IllegalStateException("행 잠금 해제 신호를 기다리지 못했습니다");
                    }
                }));

        try {
            assertThat(lockAcquired.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        jdbcTemplate.execute("SET LOCAL lock_timeout = '250ms'");
                        lockAction.run();
                    }))
                    .isInstanceOf(CannotAcquireLockException.class)
                    .hasMessageContaining("canceling statement due to lock timeout");
        } finally {
            releaseLock.countDown();
            lockHolder.get(5, TimeUnit.SECONDS);
            executor.shutdownNow();
        }
    }

    // 트랜잭션 콜백(Consumer)은 checked 예외를 던질 수 없어, 대기 중 인터럽트를 unchecked 예외로 바꿔 전파한다.
    private boolean awaitReleaseSignal(CountDownLatch releaseLock) {
        try {
            return releaseLock.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException(interrupted);
        }
    }

    private User createUser() {
        return userRepository.save(User.builder()
                .name("잠금 테스트 사용자")
                .email("lock-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("lock-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.png")
                .build());
    }
}
