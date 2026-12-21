package com.techtaurant.mainserver.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.application.S3StorageService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.dto.DraftListItemResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DisplayName("만료 임시저장 정리 통합 테스트")
class ExpiredDraftCleanupIntegrationTest extends IntegrationTest {
    // application.yml의 aws.s3.tmp-retention-days 기본값. 경계 케이스가 이 값을 기준으로 삼는다.
    private static final long RETENTION_DAYS = 14L;

    @Autowired
    private ExpiredDraftCleanupService expiredDraftCleanupService;

    @Autowired
    private TemporaryContentCleanupScheduler temporaryContentCleanupScheduler;

    @Autowired
    private PostListReadService postListReadService;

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

    @MockitoBean
    private S3StorageService s3StorageService;

    @Test
    @DisplayName("작성자를 가리지 않고 보관 기간이 지난 임시저장을 첨부와 함께 지운다")
    void deleteExpiredDrafts_expiredDraftsOfDifferentAuthors_deletesDraftsWithAttachments() {
        // given - 서로 다른 작성자의 만료된 임시저장, 각각 첨부를 하나씩 소유
        UUID firstDraftId = createDraft(createUser(), daysAgo(21));
        UUID secondDraftId = createDraft(createUser(), daysAgo(21));
        UUID firstAttachmentId = claimTmpAttachment(firstDraftId);
        UUID secondAttachmentId = claimTmpAttachment(secondDraftId);

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isEqualTo(2);
        assertThat(postRepository.existsById(firstDraftId)).isFalse();
        assertThat(postRepository.existsById(secondDraftId)).isFalse();
        assertThat(attachmentRepository.existsById(firstAttachmentId)).isFalse();
        assertThat(attachmentRepository.existsById(secondAttachmentId)).isFalse();
        verify(s3StorageService).deleteObjects(anyList());
    }

    @Test
    @DisplayName("보관 기간 경계 직전에 수정된 임시저장은 남긴다")
    void deleteExpiredDrafts_justInsideRetention_keepsDraft() {
        // given - 보관 기간 경계보다 1분 뒤에 수정된 임시저장
        UUID draftId = createDraft(createUser(), retentionBoundary().plusSeconds(60));

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isZero();
        assertThat(postRepository.existsById(draftId)).isTrue();
    }

    @Test
    @DisplayName("보관 기간 경계 직후에 수정된 임시저장은 지운다")
    void deleteExpiredDrafts_justOutsideRetention_deletesDraft() {
        // given - 보관 기간 경계보다 1분 앞서 수정된 임시저장
        UUID draftId = createDraft(createUser(), retentionBoundary().minusSeconds(60));

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isEqualTo(1);
        assertThat(postRepository.existsById(draftId)).isFalse();
    }

    @Test
    @DisplayName("임시저장이 아닌 게시물은 보관 기간이 지나도 지우지 않는다")
    void deleteExpiredDrafts_publishedPost_keepsPost() {
        // given
        UUID publishedPostId = createDraft(createUser(), daysAgo(21), PostStatusEnum.PUBLISHED);

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isZero();
        assertThat(postRepository.existsById(publishedPostId)).isTrue();
    }

    @Test
    @DisplayName("작성자를 지정하면 그 작성자의 임시저장만 지운다")
    void deleteExpiredDrafts_withAuthorId_deletesOnlyThatAuthorsDrafts() {
        // given
        User targetAuthor = createUser();
        UUID targetDraftId = createDraft(targetAuthor, daysAgo(21));
        UUID otherAuthorDraftId = createDraft(createUser(), daysAgo(21));

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, targetAuthor.getId());

        // then
        assertThat(deletedCount).isEqualTo(1);
        assertThat(postRepository.existsById(targetDraftId)).isFalse();
        assertThat(postRepository.existsById(otherAuthorDraftId)).isTrue();
    }

    @Test
    @DisplayName("한 번에 지우는 임시저장 수는 상한을 넘지 않는다")
    void deleteExpiredDrafts_moreDraftsThanLimit_deletesUpToLimit() {
        // given
        User author = createUser();
        for (int index = 0; index < 3; index++) {
            createDraft(author, daysAgo(21));
        }

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(2, null);

        // then
        assertThat(deletedCount).isEqualTo(2);
        assertThat(countDrafts()).isEqualTo(1);
    }

    @Test
    @DisplayName("썸네일로 지정된 첨부를 가진 임시저장도 외래키 위반 없이 지운다")
    void deleteExpiredDrafts_draftWithThumbnail_deletesDraftAndThumbnailAttachment() {
        // given
        UUID draftId = createDraft(createUser(), daysAgo(21));
        UUID thumbnailAttachmentId = claimTmpAttachment(draftId);
        postRepository.updateThumbnailImage(draftId, thumbnailAttachmentId);
        backdateUpdatedAt(draftId, daysAgo(21));

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isEqualTo(1);
        assertThat(postRepository.existsById(draftId)).isFalse();
        assertThat(attachmentRepository.existsById(thumbnailAttachmentId)).isFalse();
    }

    @Test
    @DisplayName("지울 임시저장이 없으면 S3를 호출하지 않는다")
    void deleteExpiredDrafts_noExpiredDraft_skipsStorageCall() {
        // given
        createDraft(createUser(), daysAgo(1));

        // when
        int deletedCount = expiredDraftCleanupService.deleteExpiredDrafts(100, null);

        // then
        assertThat(deletedCount).isZero();
        verify(s3StorageService, never()).deleteObjects(anyList());
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 임시저장과 첨부가 그대로 남아 다음 실행이 다시 지운다")
    void deleteExpiredDrafts_storageDeleteFails_keepsDraftAndAttachment() {
        // given
        UUID draftId = createDraft(createUser(), daysAgo(21));
        UUID attachmentId = claimTmpAttachment(draftId);
        doThrow(new IllegalStateException("S3 unavailable"))
                .when(s3StorageService)
                .deleteObjects(anyList());

        // when
        assertThatThrownBy(() -> expiredDraftCleanupService.deleteExpiredDrafts(100, null))
                .isInstanceOf(IllegalStateException.class);

        // then
        assertThat(postRepository.existsById(draftId)).isTrue();
        assertThat(attachmentRepository.existsById(attachmentId)).isTrue();
    }

    @Test
    @DisplayName("임시저장 목록을 조회하면 만료된 임시저장이 그 자리에서 사라진다")
    void getMyDrafts_expiredDraft_deletesAndExcludesFromResult() {
        // given
        User author = createUser();
        UUID expiredDraftId = createDraft(author, daysAgo(21));
        UUID recentDraftId = createDraft(author, daysAgo(1));

        // when
        CursorPageResponse<DraftListItemResponse> drafts =
                postListReadService.getMyDrafts(Objects.requireNonNull(author.getId()), null, 10);

        // then
        assertThat(drafts.getContent().stream()
                        .map(DraftListItemResponse::getId)
                        .toList())
                .containsExactly(recentDraftId);
        assertThat(postRepository.existsById(expiredDraftId)).isFalse();
    }

    @Test
    @DisplayName("정리가 실패해도 임시저장 목록은 그대로 응답한다")
    void getMyDrafts_cleanupFails_stillReturnsDrafts() {
        // given
        User author = createUser();
        UUID expiredDraftId = createDraft(author, daysAgo(21));
        claimTmpAttachment(expiredDraftId);
        UUID recentDraftId = createDraft(author, daysAgo(1));
        doThrow(new IllegalStateException("S3 unavailable"))
                .when(s3StorageService)
                .deleteObjects(anyList());

        // when
        CursorPageResponse<DraftListItemResponse> drafts =
                postListReadService.getMyDrafts(Objects.requireNonNull(author.getId()), null, 10);

        // then - 정리에 실패한 만료 임시저장은 남지만 목록 자체는 내려간다
        assertThat(drafts.getContent().stream()
                        .map(DraftListItemResponse::getId)
                        .toList())
                .containsExactlyInAnyOrder(expiredDraftId, recentDraftId);
        assertThat(postRepository.existsById(expiredDraftId)).isTrue();
    }

    @Test
    @DisplayName("정리 배치 한 번이 만료 임시저장과 소유되지 않은 만료 첨부를 함께 지운다")
    void deleteExpiredTemporaryContent_expiredDraftAndUnclaimedAttachment_deletesBoth() {
        // given
        UUID draftId = createDraft(createUser(), daysAgo(21));
        UUID draftAttachmentId = claimTmpAttachment(draftId);
        UUID unclaimedAttachmentId = saveTmpAttachment(daysAgo(21));

        // when
        temporaryContentCleanupScheduler.deleteExpiredTemporaryContent();

        // then
        assertThat(postRepository.existsById(draftId)).isFalse();
        assertThat(attachmentRepository.existsById(draftAttachmentId)).isFalse();
        assertThat(attachmentRepository.existsById(unclaimedAttachmentId)).isFalse();
    }

    private Instant retentionBoundary() {
        return daysAgo(RETENTION_DAYS);
    }

    private Instant daysAgo(long days) {
        return Instant.now().minus(days, ChronoUnit.DAYS);
    }

    private int countDrafts() {
        return Objects.requireNonNull(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM posts WHERE status = CAST(? AS post_status)",
                int.class,
                PostStatusEnum.DRAFT.name()));
    }

    private void backdateUpdatedAt(UUID postId, Instant updatedAt) {
        jdbcTemplate.update(
                "UPDATE posts SET updated_at_utc = ? WHERE id = ?", updatedAt.atOffset(ZoneOffset.UTC), postId);
    }

    /**
     * 소유가 기록된 첨부는 업로드 시각과 무관하게 임시저장을 따라 지워집니다.
     * 첨부를 보관 기간 안쪽으로 만들어, 삭제 근거가 첨부의 만료가 아니라 임시저장의 만료임을 드러냅니다.
     */
    private UUID claimTmpAttachment(UUID draftId) {
        UUID attachmentId = saveTmpAttachment(daysAgo(1));
        attachmentService.claimTmpAttachments(draftId, AttachmentReferenceType.POST, List.of(attachmentId));
        return attachmentId;
    }

    private UUID saveTmpAttachment(Instant createdAt) {
        Attachment attachment = Attachment.builder()
                .referenceId(null)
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

    // users.name에 UNIQUE 제약(V21)이 있어 한 테스트에서 작성자를 둘 이상 만들려면 이름도 매번 달라야 한다.
    private User createUser() {
        UUID uniqueId = UUID.randomUUID();

        return userRepository.save(User.builder()
                .name("임시저장 작성자 " + uniqueId)
                .email("draft-" + uniqueId + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("draft-" + uniqueId)
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.png")
                .build());
    }

    private UUID createDraft(User author, Instant updatedAt) {
        return createDraft(author, updatedAt, PostStatusEnum.DRAFT);
    }

    private UUID createDraft(User author, Instant updatedAt, PostStatusEnum status) {
        UUID postId = Objects.requireNonNull(postRepository
                .save(Post.builder()
                        .title("임시저장 게시물")
                        .content("본문")
                        .author(author)
                        .status(status)
                        .build())
                .getId());
        backdateUpdatedAt(postId, updatedAt);
        return postId;
    }
}
