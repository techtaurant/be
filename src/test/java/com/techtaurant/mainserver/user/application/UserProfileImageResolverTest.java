package com.techtaurant.mainserver.user.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UserProfileImageResolverTest {
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserProfileImageResolver resolver = new UserProfileImageResolver(
            attachmentService, "/static/images/user-thumbnail.png", "http://localhost:8080");

    @Test
    @DisplayName("서비스 프로필 이미지 attachment가 있으면 presigned URL을 우선 반환한다")
    void resolve_serviceAttachment_usesPresignedUrl() {
        UUID userId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        User user = createUser(userId, attachmentId, "https://example.com/fallback.jpg");
        Attachment attachment = createAttachment(userId, attachmentId);

        doReturn(Map.of(userId, List.of(attachment)))
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Map.of(attachmentId, "https://cdn.example.com/profile.png"))
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(List.of(attachment));

        String resolved = resolver.resolve(user);

        assertThat(resolved).isEqualTo("https://cdn.example.com/profile.png");
    }

    @Test
    @DisplayName("서비스 프로필 이미지 attachment URL 생성에 실패하면 기본 profileImageUrl로 fallback 한다")
    void resolve_missingAttachmentUrl_fallsBackToProfileImageUrl() {
        UUID userId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        User user = createUser(userId, attachmentId, "https://example.com/fallback.jpg");
        Attachment attachment = createAttachment(userId, attachmentId);

        doReturn(Map.of(userId, List.of(attachment)))
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(List.of(attachment));

        String resolved = resolver.resolve(user);

        assertThat(resolved).isEqualTo("https://example.com/fallback.jpg");
    }

    @Test
    @DisplayName("서비스 프로필 이미지 attachment가 없으면 기본 profileImageUrl을 사용한다")
    void resolve_withoutServiceAttachment_usesProfileImageUrl() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, null, "https://example.com/default-profile.jpg");

        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());

        String resolved = resolver.resolve(user);

        assertThat(resolved).isEqualTo("https://example.com/default-profile.jpg");
    }

    @Test
    @DisplayName("기본 profileImageUrl이 비어 있으면 기본 사용자 썸네일 URL을 사용한다")
    void resolve_blankProfileImageUrl_usesDefaultUserThumbnailUrl() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, null, "");

        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());

        String resolved = resolver.resolve(user);

        assertThat(resolved).isEqualTo("http://localhost:8080/static/images/user-thumbnail.png");
    }

    private User createUser(UUID userId, UUID attachmentId, String profileImageUrl) {
        User user = User.builder()
                .name("테스트사용자")
                .email("user@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl(profileImageUrl)
                .serviceProfileImageAttachmentId(attachmentId)
                .build();
        user.setId(userId);
        return user;
    }

    private Attachment createAttachment(UUID userId, UUID attachmentId) {
        Attachment attachment = Attachment.builder()
                .referenceId(userId)
                .referenceType(AttachmentReferenceType.USER)
                .objectKey("users/" + userId + "/" + attachmentId + "/profile.png")
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName("profile.png")
                .contentType("image/png")
                .fileSize(1024L)
                .build();
        attachment.setId(attachmentId);
        return attachment;
    }
}
