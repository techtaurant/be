package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.post.dto.PostDetailAttachmentPresignedUrlResponse;
import com.techtaurant.mainserver.post.dto.PostMetadataResponse;
import com.techtaurant.mainserver.post.entity.Post;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PostMetadataReadService {
    private final AttachmentService attachmentService;
    private final PostThumbnailResolver postThumbnailResolver;
    private final String defaultThumbnailUrl;
    private final String baseUrl;

    public PostMetadataReadService(
            AttachmentService attachmentService,
            PostThumbnailResolver postThumbnailResolver,
            @Value("${app.default-post-thumbnail-url}") String defaultThumbnailUrl,
            @Value("${swagger.base-url}") String baseUrl) {
        this.attachmentService = attachmentService;
        this.postThumbnailResolver = postThumbnailResolver;
        this.defaultThumbnailUrl = defaultThumbnailUrl;
        this.baseUrl = baseUrl;
    }

    public List<PostMetadataResponse> getPostMetadataForPosts(List<Post> posts) {
        List<UUID> loadedPostIds =
                posts.stream().map(Post::getId).filter(Objects::nonNull).toList();
        if (loadedPostIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, List<Attachment>> attachmentsByPostId =
                attachmentService.getConfirmedAttachmentsByReferenceIds(loadedPostIds, AttachmentReferenceType.POST);
        Map<UUID, String> presignedUrlByAttachmentId = generatePresignedUrlByAttachmentId(attachmentsByPostId);

        return posts.stream()
                .map(post -> {
                    UUID postId = Objects.requireNonNull(post.getId());
                    List<Attachment> postAttachments = attachmentsByPostId.get(postId);
                    List<Attachment> attachments = postAttachments == null ? Collections.emptyList() : postAttachments;
                    String thumbnailUrl = resolveThumbnailUrl(post, attachments, presignedUrlByAttachmentId);

                    return PostMetadataResponse.builder()
                            .postId(postId)
                            .viewCount(post.getViewCount())
                            .likeCount(post.getLikeCount())
                            .commentCount(post.getCommentCount())
                            .status(post.getStatus())
                            .thumbnailUrl(thumbnailUrl)
                            .attachmentPresignedUrls(
                                    buildAttachmentPresignedUrls(attachments, presignedUrlByAttachmentId))
                            .build();
                })
                .toList();
    }

    private Map<UUID, String> generatePresignedUrlByAttachmentId(Map<UUID, List<Attachment>> attachmentsByPostId) {
        List<Attachment> attachments =
                attachmentsByPostId.values().stream().flatMap(List::stream).toList();
        if (attachments.isEmpty()) {
            return Collections.emptyMap();
        }

        return attachmentService.generatePresignedDownloadUrlMapByAttachments(attachments);
    }

    private String resolveThumbnailUrl(
            Post post, List<Attachment> attachments, Map<UUID, String> presignedUrlByAttachmentId) {
        Attachment thumbnailAttachment = postThumbnailResolver.resolve(post, attachments);

        UUID thumbnailAttachmentId = thumbnailAttachment == null ? null : thumbnailAttachment.getId();
        String presignedUrl =
                thumbnailAttachmentId == null ? null : presignedUrlByAttachmentId.get(thumbnailAttachmentId);
        if (presignedUrl != null) {
            return presignedUrl;
        }
        return baseUrl + defaultThumbnailUrl;
    }

    private List<PostDetailAttachmentPresignedUrlResponse> buildAttachmentPresignedUrls(
            List<Attachment> attachments, Map<UUID, String> presignedUrlByAttachmentId) {
        List<PostDetailAttachmentPresignedUrlResponse> attachmentPresignedUrls = new ArrayList<>();
        for (Attachment attachment : attachments) {
            UUID attachmentId = attachment.getId();
            if (attachmentId == null) {
                continue;
            }
            String presignedUrl = presignedUrlByAttachmentId.get(attachmentId);
            if (presignedUrl != null) {
                attachmentPresignedUrls.add(PostDetailAttachmentPresignedUrlResponse.from(attachmentId, presignedUrl));
            }
        }
        return attachmentPresignedUrls;
    }
}
