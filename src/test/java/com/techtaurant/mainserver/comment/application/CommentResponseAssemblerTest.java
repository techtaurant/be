package com.techtaurant.mainserver.comment.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.comment.dto.CommentListResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.application.BannedUserMaskingService;
import com.techtaurant.mainserver.user.application.UserBanService;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CommentResponseAssemblerTest {
    private final UserBanService userBanService = strictMock(UserBanService.class);
    private final BannedUserMaskingService bannedUserMaskingService = strictMock(BannedUserMaskingService.class);
    private final AttachmentService attachmentService = strictMock(AttachmentService.class);
    private final UserProfileImageResolver userProfileImageResolver = new UserProfileImageResolver(
            attachmentService, "/static/images/user-thumbnail.png", "http://localhost:8080");
    private final CommentResponseAssembler commentResponseAssembler =
            new CommentResponseAssembler(userBanService, bannedUserMaskingService, userProfileImageResolver);

    @Test
    @DisplayName("서비스 프로필 이미지 attachment가 있으면 댓글 작성자 프로필 이미지에 presigned URL을 사용한다")
    void assemble_serviceProfileImageAttachment_usesPresignedAuthorProfileImageUrl() {
        UUID authorId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        User author = User.builder()
                .name("댓글 작성자")
                .email("comment@author.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("comment-author")
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/fallback-comment-author.jpg")
                .serviceProfileImageAttachmentId(attachmentId)
                .build();
        author.setId(authorId);
        Post post = Post.builder().title("게시물").content("본문").author(author).build();
        post.setId(UUID.randomUUID());
        Comment comment =
                Comment.builder().content("댓글").post(post).author(author).build();
        comment.setId(UUID.randomUUID());
        Attachment profileAttachment = createUserProfileAttachment(authorId, attachmentId);

        doReturn(Collections.emptySet()).when(userBanService).getBannedUserIds(null);
        doReturn(Map.of(authorId, List.of(profileAttachment)))
                .when(attachmentService)
                .getConfirmedAttachmentsByReferenceIds(List.of(authorId), AttachmentReferenceType.USER);
        doReturn(Map.of(attachmentId, "https://cdn.example.com/comments/author-profile.png"))
                .when(attachmentService)
                .generatePresignedDownloadUrlMapByAttachments(List.of(profileAttachment));

        List<CommentListResponse> result =
                commentResponseAssembler.assemble(List.of(comment), Collections.emptyMap(), null);

        assertThat(singleElement(result).getAuthorProfileImageUrl())
                .isEqualTo("https://cdn.example.com/comments/author-profile.png");
    }

    private Attachment createUserProfileAttachment(UUID userId, UUID attachmentId) {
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
