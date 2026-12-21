package com.techtaurant.mainserver.attachment.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlResponse;
import com.techtaurant.mainserver.attachment.dto.AttachmentPreviewUrlsRequest;
import com.techtaurant.mainserver.attachment.dto.PresignedUrlRequest;
import com.techtaurant.mainserver.attachment.dto.PresignedUrlResponse;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class AttachmentServiceTest {
    private final AttachmentRepository attachmentRepository = strictMock(AttachmentRepository.class);
    private final S3StorageService s3StorageService = strictMock(S3StorageService.class);
    private final long presignedUrlExpireMinutes = 10L;

    private final AttachmentService attachmentService =
            new AttachmentService(attachmentRepository, s3StorageService, presignedUrlExpireMinutes);

    private final UUID postId = UUID.randomUUID();

    // 파괴적 S3 삭제는 커밋 직전으로 미뤄지므로, 단위 테스트도 트랜잭션 동기화를 활성화해야 콜백이 등록된다.
    @BeforeEach
    void initTransactionSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearTransactionSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    /** 등록된 커밋 직전 콜백을 실행해 커밋 시점을 재현한다. */
    private void triggerBeforeCommit() {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.beforeCommit(false));
    }

    private Attachment makeAttachment(String objectKey) {
        return makeAttachment(objectKey, AttachmentStatus.CONFIRMED);
    }

    private Attachment makeAttachment(String objectKey, AttachmentStatus status) {
        return makeAttachment(objectKey, status, postId);
    }

    private Attachment makeAttachment(String objectKey, AttachmentStatus status, UUID referenceId) {
        Attachment attachment = Attachment.builder()
                .referenceId(referenceId)
                .referenceType(AttachmentReferenceType.POST)
                .objectKey(objectKey)
                .status(status)
                .originalFileName(objectKey.substring(objectKey.lastIndexOf("/") + 1))
                .contentType("image/jpeg")
                .fileSize(1024L)
                .build();
        attachment.setId(UUID.randomUUID());
        return attachment;
    }

    @Nested
    @DisplayName("issuePresignedUploadUrl")
    class IssuePresignedUploadUrl {
        private final PresignedUrlRequest request = PresignedUrlRequest.builder()
                .fileName("photo.jpg")
                .contentType("image/jpeg")
                .fileSize(1024L)
                .referenceType(AttachmentReferenceType.POST)
                .build();

        private final ArgumentCaptor<Attachment> attachmentSlot = ArgumentCaptor.forClass(Attachment.class);

        @BeforeEach
        void setUp() {
            doAnswer(invocation -> {
                        Attachment captured = attachmentSlot.getValue();
                        captured.setId(UUID.randomUUID());
                        return captured;
                    })
                    .when(attachmentRepository)
                    .save(attachmentSlot.capture());
            doReturn("https://s3.example.com/presigned")
                    .when(s3StorageService)
                    .generatePresignedUploadUrl(any(), any(), anyLong(), anyLong());
        }

        @Test
        @DisplayName("TMP 상태의 Attachment를 생성하고 Presigned URL을 반환한다")
        void issuePresignedUploadUrl_validRequest_returnsTmpAttachmentWithPresignedUrl() {
            // given & when
            PresignedUrlResponse response = attachmentService.issuePresignedUploadUrl(request);

            // then
            assertThat(response.getPresignedUrl()).isEqualTo("https://s3.example.com/presigned");
            assertThat(response.getObjectKey()).startsWith("tmp/");
            assertThat(response.getObjectKey()).endsWith("photo.jpg");
            assertThat(response.getAttachmentId()).isNotNull();
        }

        @Test
        @DisplayName("objectKey는 tmp/{uuid}/{fileName} 형식으로 생성된다")
        void issuePresignedUploadUrl_validRequest_generatesCorrectObjectKeyFormat() {
            // given & when
            PresignedUrlResponse response = attachmentService.issuePresignedUploadUrl(request);

            // then
            String[] parts = response.getObjectKey().split("/", -1);
            assertThat(parts).hasSize(3);
            assertThat(parts[0]).isEqualTo("tmp");
            assertThat(parts[2]).isEqualTo("photo.jpg");
        }

        @Test
        @DisplayName("Presigned URL 생성 시 요청의 contentType, 파일 크기, 만료 시간을 전달한다")
        void issuePresignedUploadUrl_validRequest_passesCorrectParamsToS3() {
            // given & when
            attachmentService.issuePresignedUploadUrl(request);

            // then
            verify(s3StorageService, atLeastOnce())
                    .generatePresignedUploadUrl(
                            argThat(objectKey -> objectKey.startsWith("tmp/")),
                            eq("image/jpeg"),
                            eq(1024L),
                            eq(presignedUrlExpireMinutes));
        }

        @Test
        @DisplayName("허용 목록에 없는 형식이면 400 예외를 던지고 Attachment를 저장하지 않는다")
        void issuePresignedUploadUrl_disallowedContentType_throwsBadRequest() {
            // given
            PresignedUrlRequest pdfRequest = request.toBuilder()
                    .fileName("doc.pdf")
                    .contentType("application/pdf")
                    .build();

            // when & then
            ApiException exception =
                    assertThrows(ApiException.class, () -> attachmentService.issuePresignedUploadUrl(pdfRequest));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            verify(attachmentRepository, never()).save(any());
        }

        @Test
        @DisplayName("SVG는 이미지여도 허용하지 않는다")
        void issuePresignedUploadUrl_svgContentType_throwsBadRequest() {
            // given
            PresignedUrlRequest svgRequest = request.toBuilder()
                    .fileName("icon.svg")
                    .contentType("image/svg+xml")
                    .build();

            // when & then
            ApiException exception =
                    assertThrows(ApiException.class, () -> attachmentService.issuePresignedUploadUrl(svgRequest));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("본문에 표시되지 않는 비디오는 허용하지 않는다")
        void issuePresignedUploadUrl_videoContentType_throwsBadRequest() {
            // given
            PresignedUrlRequest videoRequest = request.toBuilder()
                    .fileName("clip.mp4")
                    .contentType("video/mp4")
                    .build();

            // when & then
            ApiException exception =
                    assertThrows(ApiException.class, () -> attachmentService.issuePresignedUploadUrl(videoRequest));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
        }

        @Test
        @DisplayName("MIME 타입은 대소문자를 구분하지 않으며, 정규화한 값으로 저장하고 서명한다")
        void issuePresignedUploadUrl_upperCaseContentType_storesAndSignsNormalizedContentType() {
            // given
            PresignedUrlRequest upperCaseRequest = request.toBuilder()
                    .fileName("photo.png")
                    .contentType("IMAGE/PNG")
                    .build();

            // when
            attachmentService.issuePresignedUploadUrl(upperCaseRequest);

            // then
            assertThat(attachmentSlot.getValue().getContentType()).isEqualTo("image/png");
            verify(s3StorageService, atLeastOnce())
                    .generatePresignedUploadUrl(any(), eq("image/png"), anyLong(), anyLong());
        }

        @Test
        @DisplayName("MIME 타입 앞뒤 공백은 제거한 값으로 저장하고 서명한다")
        void issuePresignedUploadUrl_paddedContentType_storesAndSignsTrimmedContentType() {
            // given
            PresignedUrlRequest paddedRequest = request.toBuilder()
                    .fileName("photo.png")
                    .contentType(" image/png\r\n")
                    .build();

            // when
            attachmentService.issuePresignedUploadUrl(paddedRequest);

            // then
            assertThat(attachmentSlot.getValue().getContentType()).isEqualTo("image/png");
            verify(s3StorageService, atLeastOnce())
                    .generatePresignedUploadUrl(any(), eq("image/png"), anyLong(), anyLong());
        }
    }

    @Nested
    @DisplayName("confirmAttachmentsByIds")
    class ConfirmAttachmentsByIds {
        private final String tmpKey = "tmp/" + UUID.randomUUID() + "/photo.jpg";
        private final Attachment tmpAttachment = makeAttachment(tmpKey, AttachmentStatus.TMP, null);

        @BeforeEach
        void setUp() {
            doAnswer(invocation -> {
                        List<UUID> attachmentIds = invocation.getArgument(0);
                        return attachmentRepository.findAllById(attachmentIds);
                    })
                    .when(attachmentRepository)
                    .findAllByIdForUpdate(any());
            doReturn(true).when(s3StorageService).exists(any());
            doNothing().when(s3StorageService).copyObject(any(), any());
            doAnswer(invocation -> invocation.getArgument(0))
                    .when(attachmentRepository)
                    .saveAll(any());
        }

        @Test
        @DisplayName("빈 attachmentId 목록이면 S3 작업을 수행하지 않는다")
        void confirmAttachmentsByIds_emptyIds_skipsS3Calls() {
            // given & when
            attachmentService.confirmAttachmentsByIds(postId, AttachmentReferenceType.POST, Collections.emptyList());

            // then
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("요청한 Attachment를 찾지 못하면 404 예외를 던진다")
        void confirmAttachmentsByIds_missingAttachment_throwsNotFound() {
            // given
            UUID missingAttachmentId = UUID.randomUUID();
            doReturn(Collections.emptyList()).when(attachmentRepository).findAllById(List.of(missingAttachmentId));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId, AttachmentReferenceType.POST, List.of(missingAttachmentId)));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.NOT_FOUND);
            assertThat(exception).hasMessage("첨부파일을 찾을 수 없습니다");
        }

        @Test
        @DisplayName("요청한 Attachment 중 일부를 찾지 못해도 404 예외를 던진다")
        void confirmAttachmentsByIds_partiallyMissingAttachment_throwsNotFound() {
            // given
            UUID missingAttachmentId = UUID.randomUUID();
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId()), missingAttachmentId));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(tmpAttachment.getId()), missingAttachmentId)));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.NOT_FOUND);
            assertThat(exception).hasMessage("첨부파일을 찾을 수 없습니다");
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("다른 게시물에 확정된 Attachment를 요청하면 400 예외를 던진다")
        void confirmAttachmentsByIds_attachmentConfirmedForOtherPost_throwsBadRequest() {
            // given
            UUID otherPostId = UUID.randomUUID();
            Attachment foreignAttachment = makeAttachment(
                    "posts/" + otherPostId + "/" + UUID.randomUUID() + "/photo.jpg",
                    AttachmentStatus.CONFIRMED,
                    otherPostId);
            doReturn(List.of(foreignAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(foreignAttachment.getId())));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(foreignAttachment.getId()))));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            assertThat(exception).hasMessage("다른 대상에 연결된 첨부파일은 사용할 수 없습니다");
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("다른 게시물이 claim한 TMP Attachment를 요청하면 400 예외를 던진다")
        void confirmAttachmentsByIds_tmpAttachmentClaimedByOtherPost_throwsBadRequest() {
            // given
            UUID otherPostId = UUID.randomUUID();
            Attachment claimedTmpAttachment =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/photo.jpg", AttachmentStatus.TMP, otherPostId);
            doReturn(List.of(claimedTmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(claimedTmpAttachment.getId())));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(claimedTmpAttachment.getId()))));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            assertThat(exception).hasMessage("다른 대상에 연결된 첨부파일은 사용할 수 없습니다");
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("발급 시 지정한 대상 타입과 다른 TMP Attachment를 요청하면 400 예외를 던진다")
        void confirmAttachmentsByIds_tmpAttachmentWithMismatchedReferenceType_throwsBadRequest() {
            // given
            Attachment userTypeAttachment = makeAttachment(tmpKey, AttachmentStatus.TMP, null);
            userTypeAttachment.setReferenceType(AttachmentReferenceType.USER);
            doReturn(List.of(userTypeAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(userTypeAttachment.getId())));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(userTypeAttachment.getId()))));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            assertThat(exception).hasMessage("요청한 대상 타입과 다른 첨부파일은 사용할 수 없습니다");
            // 조용히 건너뛰고 성공하면 호출부가 확정되지 않은 ID를 썸네일 FK로 저장한다
            assertThat(userTypeAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
            verify(s3StorageService, never()).copyObject(any(), any());
            verify(attachmentRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("S3 업로드가 끝나지 않은 TMP Attachment를 요청하면 400 예외를 던진다")
        void confirmAttachmentsByIds_tmpObjectMissingInS3_throwsBadRequest() {
            // given
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));
            doReturn(false).when(s3StorageService).exists(tmpKey);

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(tmpAttachment.getId()))));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            assertThat(exception).hasMessage("업로드가 완료되지 않은 첨부파일은 사용할 수 없습니다");
            // 건너뛰고 성공하면 호출부가 미확정 ID를 썸네일 FK로 저장하므로 TMP 상태가 유지되면 안 된다
            assertThat(tmpAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
            assertThat(tmpAttachment.getReferenceId()).isNull();
            verify(s3StorageService, never()).copyObject(any(), any());
            verify(attachmentRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("여러 첨부 중 하나라도 업로드가 끝나지 않았으면 나머지도 확정하지 않는다")
        void confirmAttachmentsByIds_oneTmpObjectMissingInS3_confirmsNothing() {
            // given
            String uploadedKey = "tmp/" + UUID.randomUUID() + "/uploaded.jpg";
            Attachment uploadedAttachment = makeAttachment(uploadedKey, AttachmentStatus.TMP, null);
            doReturn(List.of(uploadedAttachment, tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(
                            Objects.requireNonNull(uploadedAttachment.getId()),
                            Objects.requireNonNull(tmpAttachment.getId())));
            doReturn(true).when(s3StorageService).exists(uploadedKey);
            doReturn(false).when(s3StorageService).exists(tmpKey);

            // when & then
            assertThrows(
                    ApiException.class,
                    () -> attachmentService.confirmAttachmentsByIds(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(
                                    Objects.requireNonNull(uploadedAttachment.getId()),
                                    Objects.requireNonNull(tmpAttachment.getId()))));

            assertThat(uploadedAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("이미 이 게시물에 확정된 Attachment는 그대로 통과시킨다")
        void confirmAttachmentsByIds_attachmentAlreadyConfirmedForSamePost_passes() {
            // given
            Attachment ownedAttachment = makeAttachment(
                    "posts/" + postId + "/" + UUID.randomUUID() + "/photo.jpg", AttachmentStatus.CONFIRMED, postId);
            doReturn(List.of(ownedAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(ownedAttachment.getId())));

            // when
            attachmentService.confirmAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(ownedAttachment.getId())));

            // then
            assertThat(ownedAttachment.getReferenceId()).isEqualTo(postId);
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("TMP 파일을 posts/{referenceId}/ 경로로 복사하고 tmp/ 원본은 남긴다")
        void confirmAttachmentsByIds_tmpAttachment_copiesS3ObjectAndKeepsSource() {
            // given
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // when
            attachmentService.confirmAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // then
            String newKey = tmpAttachment.getObjectKey();
            assertThat(newKey).startsWith("posts/" + postId + "/");
            assertThat(newKey).endsWith("photo.jpg");

            verify(s3StorageService, atLeastOnce()).copyObject(tmpKey, newKey);
            // 커밋 전에 원본을 지우면 롤백 시 DB가 가리키는 tmp/ 객체가 사라져 재시도가 막힌다.
            verify(s3StorageService, never()).deleteObjects(any());
        }

        @Test
        @DisplayName("Attachment의 status를 CONFIRMED로 변경하고 referenceId를 설정한다")
        void confirmAttachmentsByIds_tmpAttachment_updatesStatusAndReferenceId() {
            // given
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // when
            attachmentService.confirmAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // then
            assertThat(tmpAttachment.getStatus()).isEqualTo(AttachmentStatus.CONFIRMED);
            assertThat(tmpAttachment.getReferenceId()).isEqualTo(postId);
            assertThat(tmpAttachment.getReferenceType()).isEqualTo(AttachmentReferenceType.POST);
        }

        @Test
        @DisplayName("TMP 첨부 확정은 행 잠금 조회를 사용한다")
        void confirmAttachmentsByIds_tmpAttachment_usesLockedLookup() {
            // given
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // when
            attachmentService.confirmAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // then
            assertThat(tmpAttachment.getStatus()).isEqualTo(AttachmentStatus.CONFIRMED);
            assertThat(tmpAttachment.getReferenceId()).isEqualTo(postId);
            verify(attachmentRepository, times(1))
                    .findAllByIdForUpdate(List.of(Objects.requireNonNull(tmpAttachment.getId())));
        }

        @Test
        @DisplayName("USER attachment는 users/{referenceId} 경로로 이동한다")
        void confirmAttachmentsByIds_userAttachment_movesToUsersPath() {
            UUID userId = UUID.randomUUID();
            Attachment userAttachment = makeAttachment(tmpKey, AttachmentStatus.TMP, null);
            userAttachment.setReferenceType(AttachmentReferenceType.USER);
            doReturn(List.of(userAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(userAttachment.getId())));

            attachmentService.confirmAttachmentsByIds(
                    userId, AttachmentReferenceType.USER, List.of(Objects.requireNonNull(userAttachment.getId())));

            assertThat(userAttachment.getObjectKey()).startsWith("users/" + userId + "/");
            assertThat(userAttachment.getObjectKey()).endsWith("photo.jpg");
        }
    }

    @Nested
    @DisplayName("claimTmpAttachments")
    class ClaimTmpAttachments {
        @BeforeEach
        void setUp() {
            doAnswer(invocation -> {
                        List<UUID> attachmentIds = invocation.getArgument(0);
                        return attachmentRepository.findAllById(attachmentIds);
                    })
                    .when(attachmentRepository)
                    .findAllByIdForUpdate(any());
            doNothing().when(attachmentRepository).updateReferenceIdByIds(any(), any());
        }

        @Test
        @DisplayName("TMP 첨부의 소유 대상만 한 번의 UPDATE로 기록하고 상태와 tmp 경로는 그대로 둔다")
        void claimTmpAttachments_unclaimedTmpAttachment_recordsReferenceWithoutConfirming() {
            // given
            String tmpKey = "tmp/" + UUID.randomUUID() + "/photo.jpg";
            Attachment tmpAttachment = makeAttachment(tmpKey, AttachmentStatus.TMP, null);
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // when
            attachmentService.claimTmpAttachments(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(tmpAttachment.getId())));

            // then
            verify(attachmentRepository, times(1))
                    .updateReferenceIdByIds(postId, List.of(Objects.requireNonNull(tmpAttachment.getId())));
            assertThat(tmpAttachment.getStatus()).isEqualTo(AttachmentStatus.TMP);
            assertThat(tmpAttachment.getObjectKey()).isEqualTo(tmpKey);
            verify(s3StorageService, never()).copyObject(any(), any());
        }

        @Test
        @DisplayName("빈 목록이면 조회조차 하지 않는다")
        void claimTmpAttachments_emptyIds_skipsLookup() {
            // when
            attachmentService.claimTmpAttachments(postId, AttachmentReferenceType.POST, Collections.emptyList());

            // then
            verify(attachmentRepository, never()).findAllByIdForUpdate(any());
        }

        @Test
        @DisplayName("다른 게시물이 claim한 첨부를 요청하면 400 예외를 던진다")
        void claimTmpAttachments_attachmentClaimedByOtherPost_throwsBadRequest() {
            // given
            UUID otherPostId = UUID.randomUUID();
            Attachment claimedAttachment =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/photo.jpg", AttachmentStatus.TMP, otherPostId);
            doReturn(List.of(claimedAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(claimedAttachment.getId())));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.claimTmpAttachments(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(claimedAttachment.getId()))));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.BAD_REQUEST);
            assertThat(exception).hasMessage("다른 대상에 연결된 첨부파일은 사용할 수 없습니다");
        }

        @Test
        @DisplayName("존재하지 않는 첨부를 요청하면 404 예외를 던진다")
        void claimTmpAttachments_unknownAttachment_throwsNotFound() {
            // given
            UUID unknownAttachmentId = UUID.randomUUID();
            doReturn(Collections.emptyList()).when(attachmentRepository).findAllById(List.of(unknownAttachmentId));

            // when & then
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> attachmentService.claimTmpAttachments(
                            postId, AttachmentReferenceType.POST, List.of(unknownAttachmentId)));

            assertThat(exception.getStatus()).isEqualTo(DefaultStatus.NOT_FOUND);
            assertThat(exception).hasMessage("첨부파일을 찾을 수 없습니다");
        }

        @Test
        @DisplayName("이미 이 게시물에 확정된 첨부는 그대로 통과시킨다")
        void claimTmpAttachments_alreadyConfirmedForSameReference_keepsConfirmed() {
            // given
            Attachment confirmedAttachment = makeAttachment("posts/" + postId + "/" + UUID.randomUUID() + "/photo.jpg");
            doReturn(List.of(confirmedAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(confirmedAttachment.getId())));

            // when
            attachmentService.claimTmpAttachments(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(confirmedAttachment.getId())));

            // then
            assertThat(confirmedAttachment.getStatus()).isEqualTo(AttachmentStatus.CONFIRMED);
            assertThat(confirmedAttachment.getReferenceId()).isEqualTo(postId);
            verify(attachmentRepository, never()).updateReferenceIdByIds(any(), any());
        }
    }

    @Nested
    @DisplayName("deleteExpiredTmpAttachments")
    class DeleteExpiredTmpAttachments {
        @Test
        @DisplayName("보관 기간이 지난 TMP 첨부를 DB와 S3에서 삭제한다")
        void deleteExpiredTmpAttachments_expiredTmpAttachments_deletesRowsAndObjects() {
            // given
            Instant threshold = Instant.parse("2026-09-01T00:00:00Z");
            Attachment expired = makeAttachment("tmp/" + UUID.randomUUID() + "/old.jpg", AttachmentStatus.TMP, null);
            doReturn(List.of(expired))
                    .when(attachmentRepository)
                    .findAllUnclaimedByStatusAndCreatedAtBefore(AttachmentStatus.TMP, threshold, 100);
            doNothing().when(attachmentRepository).deleteAll(any());
            doReturn(Collections.emptyList()).when(s3StorageService).deleteObjects(any());

            // when
            int deletedCount = attachmentService.deleteExpiredTmpAttachments(threshold, 100);

            // then
            assertThat(deletedCount).isEqualTo(1);
            verify(attachmentRepository, atLeastOnce()).deleteAll(List.of(expired));
            verify(s3StorageService, atLeastOnce()).deleteObjects(List.of(expired.getObjectKey()));
        }

        @Test
        @DisplayName("객체를 지우지 못한 첨부는 행을 남겨 다음 실행이 다시 시도하게 한다")
        void deleteExpiredTmpAttachments_objectLeftUndeleted_keepsAttachmentRow() {
            // given - 두 건 중 한 건의 객체만 버킷에 남은 상황
            Instant threshold = Instant.parse("2026-09-01T00:00:00Z");
            Attachment reclaimed = makeAttachment("tmp/" + UUID.randomUUID() + "/gone.jpg", AttachmentStatus.TMP, null);
            Attachment undeletable =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/kept.jpg", AttachmentStatus.TMP, null);
            doReturn(List.of(reclaimed, undeletable))
                    .when(attachmentRepository)
                    .findAllUnclaimedByStatusAndCreatedAtBefore(AttachmentStatus.TMP, threshold, 100);
            doNothing().when(attachmentRepository).deleteAll(any());
            doReturn(List.of(undeletable.getObjectKey())).when(s3StorageService).deleteObjects(any());

            // when
            int deletedCount = attachmentService.deleteExpiredTmpAttachments(threshold, 100);

            // then - 남은 행이 없으면 그 객체를 다시 찾을 수단이 사라진다
            assertThat(deletedCount).isEqualTo(1);
            verify(attachmentRepository, atLeastOnce()).deleteAll(List.of(reclaimed));
        }

        @Test
        @DisplayName("대상이 없으면 삭제를 수행하지 않는다")
        void deleteExpiredTmpAttachments_noExpiredAttachments_skipsDeletion() {
            // given
            Instant threshold = Instant.parse("2026-09-01T00:00:00Z");
            doReturn(Collections.emptyList())
                    .when(attachmentRepository)
                    .findAllUnclaimedByStatusAndCreatedAtBefore(AttachmentStatus.TMP, threshold, 100);

            // when
            int deletedCount = attachmentService.deleteExpiredTmpAttachments(threshold, 100);

            // then
            assertThat(deletedCount).isZero();
            verify(attachmentRepository, never()).deleteAll(any());
        }
    }

    @Nested
    @DisplayName("issueTmpPreviewUrl")
    class IssueTmpPreviewUrl {
        @Test
        @DisplayName("TMP 첨부파일이면 미리보기 presigned URL을 반환한다")
        void issueTmpPreviewUrl_tmpAttachment_returnsPreviewUrl() {
            // given
            Attachment tmpAttachment =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/preview.jpg", AttachmentStatus.TMP, null);
            doReturn(List.of(tmpAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(tmpAttachment.getId())));
            doReturn(true).when(s3StorageService).exists(tmpAttachment.getObjectKey());
            doReturn("https://preview-url")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(tmpAttachment.getObjectKey(), presignedUrlExpireMinutes);

            // when
            AttachmentPreviewUrlResponse result =
                    attachmentService.issueTmpPreviewUrl(Objects.requireNonNull(tmpAttachment.getId()));

            // then
            assertThat(result.getAttachmentId()).isEqualTo(tmpAttachment.getId());
            assertThat(result.getObjectKey()).isEqualTo(tmpAttachment.getObjectKey());
            assertThat(result.getPresignedUrl()).isEqualTo("https://preview-url");
        }

        @Test
        @DisplayName("TMP 상태가 아니면 예외를 던진다")
        void issueTmpPreviewUrl_confirmedAttachment_throwsBadRequest() {
            // given
            Attachment confirmedAttachment = makeAttachment(
                    "posts/" + postId + "/" + UUID.randomUUID() + "/preview.jpg", AttachmentStatus.CONFIRMED);
            doReturn(List.of(confirmedAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(Objects.requireNonNull(confirmedAttachment.getId())));

            // when & then
            assertThatThrownBy(() ->
                            attachmentService.issueTmpPreviewUrl(Objects.requireNonNull(confirmedAttachment.getId())))
                    .isInstanceOf(ApiException.class)
                    .hasMessage("TMP 상태의 첨부파일만 미리보기 URL을 발급할 수 있습니다");
        }
    }

    @Nested
    @DisplayName("issueTmpPreviewUrls")
    class IssueTmpPreviewUrls {
        @Test
        @DisplayName("여러 TMP 첨부파일의 미리보기 presigned URL을 요청 순서대로 반환한다")
        void issueTmpPreviewUrls_tmpAttachments_returnsPreviewUrlsInOrder() {
            // given
            Attachment firstAttachment =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/first.jpg", AttachmentStatus.TMP, null);
            Attachment secondAttachment =
                    makeAttachment("tmp/" + UUID.randomUUID() + "/second.jpg", AttachmentStatus.TMP, null);
            doReturn(List.of(firstAttachment, secondAttachment))
                    .when(attachmentRepository)
                    .findAllById(List.of(
                            Objects.requireNonNull(secondAttachment.getId()),
                            Objects.requireNonNull(firstAttachment.getId())));
            doReturn(true).when(s3StorageService).exists(firstAttachment.getObjectKey());
            doReturn(true).when(s3StorageService).exists(secondAttachment.getObjectKey());
            doReturn("https://preview-first")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(firstAttachment.getObjectKey(), presignedUrlExpireMinutes);
            doReturn("https://preview-second")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(secondAttachment.getObjectKey(), presignedUrlExpireMinutes);

            // when
            List<AttachmentPreviewUrlResponse> result =
                    attachmentService.issueTmpPreviewUrls(AttachmentPreviewUrlsRequest.builder()
                            .attachmentIds(List.of(
                                    Objects.requireNonNull(secondAttachment.getId()),
                                    Objects.requireNonNull(firstAttachment.getId())))
                            .build());

            // then
            assertThat(result.stream()
                            .map(AttachmentPreviewUrlResponse::getAttachmentId)
                            .toList())
                    .containsExactly(
                            Objects.requireNonNull(secondAttachment.getId()),
                            Objects.requireNonNull(firstAttachment.getId()));
            assertThat(result.stream()
                            .map(AttachmentPreviewUrlResponse::getPresignedUrl)
                            .toList())
                    .containsExactly("https://preview-second", "https://preview-first");
        }
    }

    @Nested
    @DisplayName("deleteAttachmentsByReference")
    class DeleteAttachmentsByReference {
        @Test
        @DisplayName("referenceId에 연결된 모든 첨부파일을 S3와 DB에서 삭제한다")
        void deleteAttachmentsByReference_existingAttachments_deletesAllFromS3AndDb() {
            // given
            Attachment attachment1 = makeAttachment("posts/" + postId + "/uuid1/a.jpg");
            Attachment attachment2 = makeAttachment("posts/" + postId + "/uuid2/b.jpg");
            doReturn(List.of(attachment1, attachment2))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doReturn(Collections.emptyList()).when(s3StorageService).deleteObjects(any());
            doNothing()
                    .when(attachmentRepository)
                    .deleteAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);

            // when
            attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST);

            // then
            verify(attachmentRepository, atLeastOnce())
                    .deleteAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            verify(s3StorageService, never()).deleteObjects(any());

            triggerBeforeCommit();
            verify(s3StorageService, atLeastOnce())
                    .deleteObjects(argThat(objectKeys -> objectKeys.containsAll(
                            List.of("posts/" + postId + "/uuid1/a.jpg", "posts/" + postId + "/uuid2/b.jpg"))));
        }

        @Test
        @DisplayName("첨부파일이 없으면 S3 삭제와 DB 삭제를 수행하지 않는다")
        void deleteAttachmentsByReference_noAttachments_skipsAllDeletion() {
            // given
            doReturn(Collections.emptyList())
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);

            // when
            attachmentService.deleteAttachmentsByReference(postId, AttachmentReferenceType.POST);

            // then
            verify(s3StorageService, never()).deleteObjects(any());
            verify(attachmentRepository, never()).deleteAllByReferenceIdAndReferenceType(any(), any());
        }
    }

    @Nested
    @DisplayName("deleteOrphanedAttachmentsByIds")
    class DeleteOrphanedAttachmentsByIds {
        @Test
        @DisplayName("keepAttachmentIds에 없는 첨부파일을 S3와 DB에서 삭제한다")
        void deleteOrphanedAttachmentsByIds_orphanExists_deletesOrphansOnly() {
            // given
            Attachment keepAttachment = makeAttachment("posts/" + postId + "/uuid1/keep.jpg");
            Attachment orphanAttachment = makeAttachment("posts/" + postId + "/uuid2/orphan.jpg");

            doReturn(List.of(orphanAttachment))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceTypeAndIdNotIn(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(keepAttachment.getId())));
            doReturn(Collections.emptyList()).when(s3StorageService).deleteObjects(any());
            doNothing().when(attachmentRepository).deleteAll(any());

            // when
            attachmentService.deleteOrphanedAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(keepAttachment.getId())));

            // then
            verify(attachmentRepository, atLeastOnce()).deleteAll(List.of(orphanAttachment));
            verify(s3StorageService, never()).deleteObjects(any());

            triggerBeforeCommit();
            verify(s3StorageService, atLeastOnce()).deleteObjects(List.of(orphanAttachment.getObjectKey()));
        }

        @Test
        @DisplayName("고아 파일이 없으면 S3 삭제를 수행하지 않는다")
        void deleteOrphanedAttachmentsByIds_noOrphans_skipsDeletion() {
            // given
            Attachment keepAttachment = makeAttachment("posts/" + postId + "/uuid1/keep.jpg");

            doReturn(Collections.emptyList())
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceTypeAndIdNotIn(
                            postId,
                            AttachmentReferenceType.POST,
                            List.of(Objects.requireNonNull(keepAttachment.getId())));

            // when
            attachmentService.deleteOrphanedAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, List.of(Objects.requireNonNull(keepAttachment.getId())));

            // then
            verify(s3StorageService, never()).deleteObjects(any());
        }

        @Test
        @DisplayName("keepAttachmentIds가 비어 있으면 reference에 연결된 첨부를 모두 orphan으로 조회한다")
        void deleteOrphanedAttachmentsByIds_withoutKeepIds_loadsAllAttachments() {
            // given
            Attachment orphanAttachment = makeAttachment("posts/" + postId + "/uuid2/orphan.jpg");

            doReturn(List.of(orphanAttachment))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doReturn(Collections.emptyList()).when(s3StorageService).deleteObjects(any());
            doNothing().when(attachmentRepository).deleteAll(any());

            // when
            attachmentService.deleteOrphanedAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, Collections.emptyList());

            // then
            verify(attachmentRepository, atLeastOnce())
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            verify(attachmentRepository, never()).findAllByReferenceIdAndReferenceTypeAndIdNotIn(any(), any(), any());
            verify(attachmentRepository, atLeastOnce()).deleteAll(List.of(orphanAttachment));

            triggerBeforeCommit();
            verify(s3StorageService, atLeastOnce()).deleteObjects(List.of(orphanAttachment.getObjectKey()));
        }

        @Test
        @DisplayName("커밋 직전 S3 삭제가 실패하면 예외를 전파해 트랜잭션을 롤백시킨다")
        void deleteOrphanedAttachmentsByIds_s3DeleteFailsBeforeCommit_propagatesException() {
            // given
            Attachment orphanAttachment = makeAttachment("posts/" + postId + "/uuid2/orphan.jpg");

            doReturn(List.of(orphanAttachment))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doNothing().when(attachmentRepository).deleteAll(any());
            doThrow(new RuntimeException("S3 unavailable"))
                    .when(s3StorageService)
                    .deleteObjects(any());

            // when
            attachmentService.deleteOrphanedAttachmentsByIds(
                    postId, AttachmentReferenceType.POST, Collections.emptyList());

            // then
            // 여기서 예외를 가두면 객체가 남은 채 첨부 행만 사라져 다음 요청이 같은 키를 재시도할 수 없다.
            assertThatThrownBy(() -> triggerBeforeCommit())
                    .isInstanceOf(RuntimeException.class)
                    .hasMessage("S3 unavailable");
            verify(s3StorageService, atLeastOnce()).deleteObjects(List.of(orphanAttachment.getObjectKey()));
        }
    }

    @Nested
    @DisplayName("generatePresignedDownloadUrlMapByReference")
    class GeneratePresignedDownloadUrlMapByReference {
        @Test
        @DisplayName("연결된 CONFIRMED 첨부파일의 attachmentId → URL 맵을 반환한다")
        void generatePresignedDownloadUrlMapByReference_confirmedAttachments_returnsUrlMap() {
            // given
            Attachment included = makeAttachment("posts/" + postId + "/uuid1/a.jpg", AttachmentStatus.CONFIRMED);
            Attachment excluded = makeAttachment("posts/" + postId + "/uuid2/b.jpg", AttachmentStatus.CONFIRMED);

            doReturn(List.of(included, excluded))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doReturn("https://url1")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(included.getObjectKey(), presignedUrlExpireMinutes);
            doReturn("https://url2")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(excluded.getObjectKey(), presignedUrlExpireMinutes);

            // when
            Map<UUID, String> result =
                    attachmentService.generatePresignedDownloadUrlMapByReference(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result)
                    .containsKeys(Objects.requireNonNull(included.getId()), Objects.requireNonNull(excluded.getId()));
            assertThat(result.get(Objects.requireNonNull(included.getId()))).isEqualTo("https://url1");
            assertThat(result.get(Objects.requireNonNull(excluded.getId()))).isEqualTo("https://url2");
        }
    }

    @Nested
    @DisplayName("generatePresignedDownloadUrlMap")
    class GeneratePresignedDownloadUrlMap {
        @Test
        @DisplayName("CONFIRMED 첨부파일의 objectKey → presigned GET URL 맵을 반환한다")
        void generatePresignedDownloadUrlMap_confirmedAttachments_returnsUrlMap() {
            // given
            String key1 = "posts/" + postId + "/uuid1/a.jpg";
            String key2 = "posts/" + postId + "/uuid2/b.jpg";
            Attachment confirmed1 = makeAttachment(key1, AttachmentStatus.CONFIRMED);
            Attachment confirmed2 = makeAttachment(key2, AttachmentStatus.CONFIRMED);

            doReturn(List.of(confirmed1, confirmed2))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doReturn("https://url1")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(key1, presignedUrlExpireMinutes);
            doReturn("https://url2")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(key2, presignedUrlExpireMinutes);

            // when
            Map<String, String> result =
                    attachmentService.generatePresignedDownloadUrlMap(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result).hasSize(2);
            assertThat(result.get(key1)).isEqualTo("https://url1");
            assertThat(result.get(key2)).isEqualTo("https://url2");
        }

        @Test
        @DisplayName("TMP 상태의 첨부파일은 URL 맵에 포함하지 않는다")
        void generatePresignedDownloadUrlMap_tmpAttachment_excludedFromMap() {
            // given
            String confirmedKey = "posts/" + postId + "/uuid1/confirmed.jpg";
            String tmpKey = "tmp/" + UUID.randomUUID() + "/tmp.jpg";
            Attachment confirmed = makeAttachment(confirmedKey, AttachmentStatus.CONFIRMED);
            Attachment tmp = makeAttachment(tmpKey, AttachmentStatus.TMP);

            doReturn(List.of(confirmed, tmp))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);
            doReturn("https://url")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(confirmedKey, presignedUrlExpireMinutes);

            // when
            Map<String, String> result =
                    attachmentService.generatePresignedDownloadUrlMap(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result).hasSize(1);
            assertThat(result).containsKey(confirmedKey);
            assertThat(result).doesNotContainKey(tmpKey);
        }

        @Test
        @DisplayName("첨부파일이 없으면 빈 맵을 반환한다")
        void generatePresignedDownloadUrlMap_noAttachments_returnsEmptyMap() {
            // given
            doReturn(Collections.emptyList())
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);

            // when
            Map<String, String> result =
                    attachmentService.generatePresignedDownloadUrlMap(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result).isEmpty();
            verify(s3StorageService, never()).generatePresignedDownloadUrl(any(), anyLong());
        }
    }

    @Nested
    @DisplayName("generatePresignedDownloadUrlMapByAttachments")
    class GeneratePresignedDownloadUrlMapByAttachments {
        @Test
        @DisplayName("전달된 CONFIRMED 첨부파일 목록으로 attachmentId → URL 맵을 만든다")
        void generatePresignedDownloadUrlMapByAttachments_confirmedAttachments_returnsUrlMap() {
            // given
            Attachment confirmed1 = makeAttachment("posts/" + postId + "/uuid1/a.jpg", AttachmentStatus.CONFIRMED);
            Attachment confirmed2 = makeAttachment("posts/" + postId + "/uuid2/b.jpg", AttachmentStatus.CONFIRMED);
            doReturn("https://url1")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(confirmed1.getObjectKey(), presignedUrlExpireMinutes);
            doReturn("https://url2")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(confirmed2.getObjectKey(), presignedUrlExpireMinutes);

            // when
            Map<UUID, String> result =
                    attachmentService.generatePresignedDownloadUrlMapByAttachments(List.of(confirmed1, confirmed2));

            // then
            assertThat(result.get(Objects.requireNonNull(confirmed1.getId()))).isEqualTo("https://url1");
            assertThat(result.get(Objects.requireNonNull(confirmed2.getId()))).isEqualTo("https://url2");
        }

        @Test
        @DisplayName("TMP 첨부파일은 제외한다")
        void generatePresignedDownloadUrlMapByAttachments_tmpAttachment_excluded() {
            // given
            Attachment confirmed = makeAttachment("posts/" + postId + "/uuid1/a.jpg", AttachmentStatus.CONFIRMED);
            Attachment tmp = makeAttachment("tmp/" + UUID.randomUUID() + "/tmp.jpg", AttachmentStatus.TMP, null);
            doReturn("https://url")
                    .when(s3StorageService)
                    .generatePresignedDownloadUrl(confirmed.getObjectKey(), presignedUrlExpireMinutes);

            // when
            Map<UUID, String> result =
                    attachmentService.generatePresignedDownloadUrlMapByAttachments(List.of(confirmed, tmp));

            // then
            assertThat(result).hasSize(1);
            assertThat(result).containsKey(Objects.requireNonNull(confirmed.getId()));
            assertThat(result).doesNotContainKey(Objects.requireNonNull(tmp.getId()));
        }
    }

    @Nested
    @DisplayName("getConfirmedAttachments")
    class GetConfirmedAttachments {
        @Test
        @DisplayName("CONFIRMED 상태의 첨부파일만 반환한다")
        void getConfirmedAttachments_mixedStatuses_returnsOnlyConfirmed() {
            // given
            Attachment confirmed = makeAttachment("posts/" + postId + "/uuid1/a.jpg", AttachmentStatus.CONFIRMED);
            Attachment tmp = makeAttachment("tmp/" + UUID.randomUUID() + "/b.jpg", AttachmentStatus.TMP);

            doReturn(List.of(confirmed, tmp))
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);

            // when
            List<Attachment> result = attachmentService.getConfirmedAttachments(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getStatus()).isEqualTo(AttachmentStatus.CONFIRMED);
            assertThat(result.get(0).getObjectKey()).isEqualTo("posts/" + postId + "/uuid1/a.jpg");
        }

        @Test
        @DisplayName("첨부파일이 없으면 빈 목록을 반환한다")
        void getConfirmedAttachments_noAttachments_returnsEmptyList() {
            // given
            doReturn(Collections.emptyList())
                    .when(attachmentRepository)
                    .findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST);

            // when
            List<Attachment> result = attachmentService.getConfirmedAttachments(postId, AttachmentReferenceType.POST);

            // then
            assertThat(result).isEmpty();
        }
    }
}
