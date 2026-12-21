package com.techtaurant.mainserver.user.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class UserResponseAssemblerTest {
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserProfileImageResolver userProfileImageResolver = new UserProfileImageResolver(
            attachmentService, "/static/images/user-thumbnail.png", "http://localhost:8080");
    private final UserResponseAssembler userResponseAssembler = new UserResponseAssembler(userProfileImageResolver);

    @Test
    @DisplayName("서비스 프로필 이미지 attachment가 있으면 presigned URL을 우선 반환한다")
    void assemble_serviceProfileImageAttachment_usesPresignedUrl() {
        UUID userId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        User user = createUser(userId, attachmentId);
        Attachment attachment = createAttachment(userId, attachmentId);

        doReturn(Map.of(userId, List.of(attachment)))
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Map.of(attachmentId, "https://cdn.example.com/profile.png"))
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(List.of(attachment));

        UserResponse response = userResponseAssembler.assemble(user);

        assertThat(response.getProfileImageUrl()).isEqualTo("https://cdn.example.com/profile.png");
    }

    @Test
    @DisplayName("서비스 프로필 이미지 attachment가 없으면 기본 profileImageUrl을 사용한다")
    void assemble_withoutServiceProfileImage_usesFallbackUrl() {
        UUID userId = UUID.randomUUID();
        User user = createUser(userId, null);

        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(userId), AttachmentReferenceType.USER);
        doReturn(Collections.emptyMap())
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(Collections.emptyList());

        UserResponse response = userResponseAssembler.assemble(user);

        assertThat(response.getProfileImageUrl()).isEqualTo("https://example.com/default-profile.jpg");
    }

    private User createUser(UUID userId, UUID attachmentId) {
        User user = User.builder()
                .name("테스트사용자")
                .email("user@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/default-profile.jpg")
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
