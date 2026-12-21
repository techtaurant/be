package com.techtaurant.mainserver.attachment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.policy.TemporaryContentRetention;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DisplayName("미확정 첨부 정리 배치 통합 테스트")
class AttachmentCleanupIntegrationTest extends IntegrationTest {
    @Autowired
    private AttachmentService attachmentService;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TemporaryContentRetention temporaryContentRetention;

    @MockitoBean
    private S3StorageService s3StorageService;

    @Test
    @DisplayName("임시저장이 소유를 기록한 첨부는 업로드 시각이 보관 기간을 넘겨도 배치가 지우지 않는다")
    void deleteExpiredTmpAttachments_claimedByDraft_keepsAttachmentAndThumbnail() {
        // given - 업로드는 보관 기간 이전이지만 임시저장이 소유를 기록해 둔 첨부
        UUID draftPostId = createDraftPost();
        UUID claimedAttachmentId = saveTmpAttachment(null, daysAgo(20));
        attachmentService.claimTmpAttachments(draftPostId, AttachmentReferenceType.POST, List.of(claimedAttachmentId));
        postRepository.updateThumbnailImage(draftPostId, claimedAttachmentId);

        // when
        int deletedCount = attachmentService.deleteExpiredTmpAttachments(expirationThreshold(), 100);

        // then
        assertThat(deletedCount).isZero();
        assertThat(attachmentRepository.existsById(claimedAttachmentId)).isTrue();
        assertThat(findThumbnailImage(draftPostId)).isEqualTo(claimedAttachmentId);
    }

    @Test
    @DisplayName("어느 대상에도 소유가 기록되지 않은 만료 첨부는 배치가 지운다")
    void deleteExpiredTmpAttachments_unclaimedAndExpired_deletesAttachment() {
        // given
        UUID unclaimedAttachmentId = saveTmpAttachment(null, daysAgo(20));

        // when
        int deletedCount = attachmentService.deleteExpiredTmpAttachments(expirationThreshold(), 100);

        // then
        assertThat(deletedCount).isEqualTo(1);
        assertThat(attachmentRepository.existsById(unclaimedAttachmentId)).isFalse();
    }

    @Test
    @DisplayName("소유가 기록되지 않았어도 보관 기간 안이면 배치가 지우지 않는다")
    void deleteExpiredTmpAttachments_unclaimedWithinRetention_keepsAttachment() {
        // given
        UUID recentAttachmentId = saveTmpAttachment(null, daysAgo(1));

        // when
        int deletedCount = attachmentService.deleteExpiredTmpAttachments(expirationThreshold(), 100);

        // then
        assertThat(deletedCount).isZero();
        assertThat(attachmentRepository.existsById(recentAttachmentId)).isTrue();
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 첨부 행이 남아 다음 실행이 다시 지운다")
    void deleteExpiredTmpAttachments_storageDeleteFails_keepsAttachment() {
        // given
        UUID unclaimedAttachmentId = saveTmpAttachment(null, daysAgo(20));
        doThrow(new IllegalStateException("S3 unavailable"))
                .when(s3StorageService)
                .deleteObjects(anyList());

        // when
        assertThatThrownBy(() -> attachmentService.deleteExpiredTmpAttachments(expirationThreshold(), 100))
                .isInstanceOf(IllegalStateException.class);

        // then
        assertThat(attachmentRepository.existsById(unclaimedAttachmentId)).isTrue();
    }

    @Test
    @DisplayName("객체가 버킷에 남은 첨부만 남기고 나머지는 회수한다")
    void deleteExpiredTmpAttachments_objectLeftUndeleted_keepsOnlyThatAttachment() {
        // given - 두 건 중 한 건의 객체만 지우지 못한 응답
        UUID reclaimedAttachmentId = saveTmpAttachment(null, daysAgo(20));
        UUID keptAttachmentId = saveTmpAttachment(null, daysAgo(20));
        String keptObjectKey = attachmentRepository
                .findAllById(List.of(keptAttachmentId))
                .iterator()
                .next()
                .getObjectKey();
        doReturn(List.of(keptObjectKey)).when(s3StorageService).deleteObjects(anyList());

        // when
        int deletedCount = attachmentService.deleteExpiredTmpAttachments(expirationThreshold(), 100);

        // then - 행까지 지우면 남은 객체를 다시 찾을 수단이 사라진다
        assertThat(deletedCount).isEqualTo(1);
        assertThat(attachmentRepository.existsById(reclaimedAttachmentId)).isFalse();
        assertThat(attachmentRepository.existsById(keptAttachmentId)).isTrue();
    }

    private Instant expirationThreshold() {
        return temporaryContentRetention.expirationThreshold();
    }

    private Instant daysAgo(long days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    private UUID findThumbnailImage(UUID postId) {
        return jdbcTemplate.queryForObject("SELECT thumbnail_image FROM posts WHERE id = ?", UUID.class, postId);
    }

    private UUID saveTmpAttachment(UUID referenceId, Instant createdAt) {
        Attachment attachment = Attachment.builder()
                .referenceId(referenceId)
                .referenceType(AttachmentReferenceType.POST)
                .objectKey("tmp/" + UUID.randomUUID() + "/image.jpg")
                .status(AttachmentStatus.TMP)
                .originalFileName("image.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();
        attachment.setCreatedAt(createdAt);
        return Objects.requireNonNull(attachmentRepository.save(attachment).getId());
    }

    private UUID createDraftPost() {
        User author = userRepository.save(User.builder()
                .name("임시저장 작성자")
                .email("draft-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("draft-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.png")
                .build());

        return Objects.requireNonNull(postRepository
                .save(Post.builder()
                        .title("임시저장 게시물")
                        .content("본문")
                        .author(author)
                        .status(PostStatusEnum.DRAFT)
                        .build())
                .getId());
    }
}
