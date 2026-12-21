package com.techtaurant.mainserver.post.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.techtaurant.mainserver.attachment.application.S3StorageService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.post.dto.CreatePostRequest;
import com.techtaurant.mainserver.post.dto.PostResponse;
import com.techtaurant.mainserver.post.dto.UpdatePostRequest;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 게시물 저장 경로가 응답 값뿐 아니라 DB에도 반영되는지 검증한다.
 *
 * 리포지터리를 mock으로 대체하면 저장 이후 엔티티에 대입한 값이 in-memory로만 남아도 통과하므로,
 * 이 테스트는 실제 DB에 저장한 뒤 다시 읽어 확인한다.
 */
@DisplayName("게시물 저장 영속성 통합 테스트")
class PostWriteServicePersistenceTest extends IntegrationTest {
    @Autowired
    private PostWriteService postWriteService;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private UserRepository userRepository;

    // 게시물 삭제는 커밋 직전에 첨부의 S3 객체까지 지운다. 실제 버킷이 없는 환경에서 그 삭제가 실패하면
    // 삭제 트랜잭션이 통째로 롤백되어, 이 테스트가 보려는 DB 반영 결과를 확인할 수 없다.
    @MockitoBean
    private S3StorageService s3StorageService;

    private User author;

    @BeforeEach
    void setUpAuthor() {
        author = userRepository.saveAndFlush(User.builder()
                .name("작성자")
                .email("author-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("author-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/author.png")
                .build());
    }

    @Test
    @DisplayName("지정한 thumbnailAttachmentId는 DB에 저장되어 재조회 시에도 유지된다")
    void createPostPersistsRequestedThumbnailAttachmentId() {
        // Given
        UUID thumbnailAttachmentId = saveConfirmedAttachment();

        // When
        PostResponse response = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("썸네일이 있는 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.PUBLISHED)
                        .thumbnailAttachmentId(thumbnailAttachmentId)
                        .build());

        // Then
        Post reloadedPost = postRepository.findById(response.getId()).orElseThrow();
        assertThat(reloadedPost.getThumbnailImage()).isEqualTo(thumbnailAttachmentId);
        assertThat(response.getUpdatedAt()).isEqualTo(reloadedPost.getUpdatedAt());
    }

    @Test
    @DisplayName("존재하지 않는 thumbnailAttachmentId는 FK 위반이 아니라 NOT_FOUND로 실패한다")
    void createPostWithUnknownThumbnailAttachmentIdFailsWithNotFound() {
        // Given
        UUID unknownAttachmentId = UUID.randomUUID();

        // When & Then
        assertThatThrownBy(() -> postWriteService.createPost(
                        Objects.requireNonNull(author.getId()),
                        CreatePostRequest.builder()
                                .title("존재하지 않는 썸네일을 가리키는 게시물")
                                .content("본문입니다.")
                                .status(PostStatusEnum.PUBLISHED)
                                .thumbnailAttachmentId(unknownAttachmentId)
                                .build()))
                .isInstanceOf(ApiException.class)
                .hasMessage("첨부파일을 찾을 수 없습니다");
    }

    @Test
    @DisplayName("요청한 createdAt은 DB에 저장되어 재조회 시에도 유지된다")
    void createPostPersistsRequestedCreatedAt() {
        // Given
        Instant requestedCreatedAt = Instant.parse("2026-04-25T10:15:30Z");

        // When
        PostResponse response = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("과거 시각으로 등록한 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.PUBLISHED)
                        .createdAt(requestedCreatedAt)
                        .build());

        // Then
        Post reloadedPost = postRepository.findById(response.getId()).orElseThrow();
        assertThat(reloadedPost.getCreatedAt()).isEqualTo(requestedCreatedAt);
    }

    @Test
    @DisplayName("수정으로 교체한 썸네일은 DB에 저장되어 재조회 시에도 유지된다")
    void updatePostPersistsReplacedThumbnailAttachmentId() {
        // Given
        UUID originalThumbnailAttachmentId = saveConfirmedAttachment();
        UUID replacedThumbnailAttachmentId = saveConfirmedAttachment();
        PostResponse createdPost = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("썸네일을 교체할 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.PUBLISHED)
                        .thumbnailAttachmentId(originalThumbnailAttachmentId)
                        .build());

        // When
        postWriteService.updatePost(
                createdPost.getId(),
                UpdatePostRequest.builder()
                        .thumbnailAttachmentId(replacedThumbnailAttachmentId)
                        .build(),
                Objects.requireNonNull(author.getId()));

        // Then
        Post reloadedPost = postRepository.findById(createdPost.getId()).orElseThrow();
        assertThat(reloadedPost.getThumbnailImage()).isEqualTo(replacedThumbnailAttachmentId);
    }

    @Test
    @DisplayName("DRAFT로 저장한 썸네일은 tmp 경로의 미확정 첨부인 채로 DB에 유지된다")
    void createDraftPostPersistsThumbnailAttachmentIdWithoutConfirming() {
        // Given
        UUID thumbnailAttachmentId = saveTmpAttachment();

        // When
        PostResponse response = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("임시저장 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.DRAFT)
                        .thumbnailAttachmentId(thumbnailAttachmentId)
                        .build());

        // Then
        Post reloadedPost = postRepository.findById(response.getId()).orElseThrow();
        assertThat(reloadedPost.getThumbnailImage()).isEqualTo(thumbnailAttachmentId);

        Attachment reloadedAttachment = singleElement(attachmentRepository.findAllById(List.of(thumbnailAttachmentId)));
        assertThat(reloadedAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
        assertThat(reloadedAttachment.getObjectKey()).startsWith("tmp/");
    }

    @Test
    @DisplayName("DRAFT로 저장한 본문 첨부와 썸네일은 확정 없이 그 게시물 소유로 기록된다")
    void createDraftPostClaimsAttachmentsWithoutConfirming() {
        // Given
        UUID bodyAttachmentId = saveTmpAttachment();
        UUID thumbnailAttachmentId = saveTmpAttachment();

        // When
        PostResponse response = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("임시저장 게시물")
                        .content("<img src=\"" + bodyAttachmentId + "\" />")
                        .status(PostStatusEnum.DRAFT)
                        .attachmentIds(List.of(bodyAttachmentId))
                        .thumbnailAttachmentId(thumbnailAttachmentId)
                        .build());

        // Then
        List<Attachment> claimed = attachmentRepository.findAllById(List.of(bodyAttachmentId, thumbnailAttachmentId));
        assertThat(claimed).allSatisfy(attachment -> {
            assertThat(attachment.getReferenceId()).isEqualTo(response.getId());
            assertThat(attachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
            assertThat(attachment.getObjectKey()).startsWith("tmp/");
        });
    }

    @Test
    @DisplayName("DRAFT를 삭제하면 확정되지 않은 첨부 행도 함께 지워진다")
    void deleteDraftPostAlsoDeletesClaimedTmpAttachments() {
        // Given
        UUID bodyAttachmentId = saveTmpAttachment();
        PostResponse createdPost = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("삭제할 임시저장 게시물")
                        .content("<img src=\"" + bodyAttachmentId + "\" />")
                        .status(PostStatusEnum.DRAFT)
                        .attachmentIds(List.of(bodyAttachmentId))
                        .build());

        // When
        postWriteService.deletePost(createdPost.getId(), Objects.requireNonNull(author.getId()));

        // Then
        assertThat(attachmentRepository.findAllById(List.of(bodyAttachmentId))).isEmpty();
    }

    @Test
    @DisplayName("다른 게시물이 이미 소유한 첨부를 DRAFT 썸네일로 지정하면 400으로 거부한다")
    void createDraftPostWithAttachmentOwnedByOtherPostFailsWithBadRequest() {
        // Given
        UUID thumbnailAttachmentId = saveTmpAttachment();
        postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("썸네일을 먼저 차지한 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.DRAFT)
                        .thumbnailAttachmentId(thumbnailAttachmentId)
                        .build());

        // When & Then
        assertThatThrownBy(() -> postWriteService.createPost(
                        Objects.requireNonNull(author.getId()),
                        CreatePostRequest.builder()
                                .title("같은 썸네일을 노리는 게시물")
                                .content("본문입니다.")
                                .status(PostStatusEnum.DRAFT)
                                .thumbnailAttachmentId(thumbnailAttachmentId)
                                .build()))
                .isInstanceOf(ApiException.class)
                .hasMessage("다른 대상에 연결된 첨부파일은 사용할 수 없습니다");
    }

    @Test
    @DisplayName("DRAFT 수정으로 지정한 썸네일도 tmp 경로의 미확정 첨부인 채로 DB에 유지된다")
    void updateDraftPostPersistsThumbnailAttachmentIdWithoutConfirming() {
        // Given
        UUID thumbnailAttachmentId = saveTmpAttachment();
        PostResponse createdPost = postWriteService.createPost(
                Objects.requireNonNull(author.getId()),
                CreatePostRequest.builder()
                        .title("썸네일을 나중에 고를 임시저장 게시물")
                        .content("본문입니다.")
                        .status(PostStatusEnum.DRAFT)
                        .build());

        // When
        postWriteService.updatePost(
                createdPost.getId(),
                UpdatePostRequest.builder()
                        .thumbnailAttachmentId(thumbnailAttachmentId)
                        .build(),
                Objects.requireNonNull(author.getId()));

        // Then
        Post reloadedPost = postRepository.findById(createdPost.getId()).orElseThrow();
        assertThat(reloadedPost.getThumbnailImage()).isEqualTo(thumbnailAttachmentId);

        Attachment reloadedAttachment = singleElement(attachmentRepository.findAllById(List.of(thumbnailAttachmentId)));
        assertThat(reloadedAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
        assertThat(reloadedAttachment.getObjectKey()).startsWith("tmp/");
    }

    @Test
    @DisplayName("DRAFT도 존재하지 않는 thumbnailAttachmentId는 FK 위반이 아니라 NOT_FOUND로 실패한다")
    void createDraftPostWithUnknownThumbnailAttachmentIdFailsWithNotFound() {
        // Given
        UUID unknownAttachmentId = UUID.randomUUID();

        // When & Then
        assertThatThrownBy(() -> postWriteService.createPost(
                        Objects.requireNonNull(author.getId()),
                        CreatePostRequest.builder()
                                .title("존재하지 않는 썸네일을 가리키는 임시저장 게시물")
                                .content("본문입니다.")
                                .status(PostStatusEnum.DRAFT)
                                .thumbnailAttachmentId(unknownAttachmentId)
                                .build()))
                .isInstanceOf(ApiException.class)
                .hasMessage("첨부파일을 찾을 수 없습니다");
    }

    /**
     * confirm 대상에서 제외되도록 CONFIRMED 상태로 저장해 S3 호출 없이 첨부 ID만 확보한다.
     */
    private UUID saveConfirmedAttachment() {
        Attachment attachment = attachmentRepository.save(Attachment.builder()
                .referenceType(AttachmentReferenceType.POST)
                .objectKey("posts/" + UUID.randomUUID() + "/thumbnail.png")
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName("thumbnail.png")
                .contentType("image/png")
                .fileSize(1024L)
                .build());

        return Objects.requireNonNull(attachment.getId());
    }

    /**
     * DRAFT는 첨부를 확정하지 않으므로, 임시저장 썸네일이 실제로 거치는 TMP 상태와 tmp 경로 그대로 저장한다.
     */
    private UUID saveTmpAttachment() {
        Attachment attachment = attachmentRepository.save(Attachment.builder()
                .referenceType(AttachmentReferenceType.POST)
                .objectKey("tmp/" + UUID.randomUUID() + "/thumbnail.png")
                .status(AttachmentStatus.TMP)
                .originalFileName("thumbnail.png")
                .contentType("image/png")
                .fileSize(1024L)
                .build());

        return Objects.requireNonNull(attachment.getId());
    }

    // Kotlin의 single()처럼 원소가 정확히 하나일 때만 그 원소를 돌려주고, 아니면 같은 종류의 예외를 던진다.
    private static <T> T singleElement(List<T> elements) {
        if (elements.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (elements.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return elements.get(0);
    }
}
