package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.post.application.PostThumbnailResolver;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.application.UserProfileImageResolver;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class NotificationPayloadResourceResolver {
    private final UserRepository userRepository;
    private final PostRepository postRepository;
    private final AttachmentService attachmentService;
    private final UserProfileImageResolver userProfileImageResolver;
    private final PostThumbnailResolver postThumbnailResolver;
    private final String defaultPostThumbnailUrl;
    private final String defaultUserThumbnailUrl;
    private final String baseUrl;

    public NotificationPayloadResourceResolver(
            UserRepository userRepository,
            PostRepository postRepository,
            AttachmentService attachmentService,
            UserProfileImageResolver userProfileImageResolver,
            PostThumbnailResolver postThumbnailResolver,
            @Value("${app.default-post-thumbnail-url}") String defaultPostThumbnailUrl,
            @Value("${app.default-user-thumbnail-url:/static/images/user-thumbnail.png}")
                    String defaultUserThumbnailUrl,
            @Value("${swagger.base-url}") String baseUrl) {
        this.userRepository = userRepository;
        this.postRepository = postRepository;
        this.attachmentService = attachmentService;
        this.userProfileImageResolver = userProfileImageResolver;
        this.postThumbnailResolver = postThumbnailResolver;
        this.defaultPostThumbnailUrl = defaultPostThumbnailUrl;
        this.defaultUserThumbnailUrl = defaultUserThumbnailUrl;
        this.baseUrl = baseUrl;
    }

    public Map<UUID, User> findUsersById(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<UUID> distinctUserIds = new ArrayList<>(new LinkedHashSet<>(userIds));
        Map<UUID, User> usersById = new LinkedHashMap<>();
        for (User user : userRepository.findAllById(distinctUserIds)) {
            usersById.put(Objects.requireNonNull(user.getId()), user);
        }
        return usersById;
    }

    public Map<UUID, Post> findPostsById(Collection<UUID> postIds) {
        if (postIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<UUID> distinctPostIds = new ArrayList<>(new LinkedHashSet<>(postIds));
        Map<UUID, Post> postsById = new LinkedHashMap<>();
        for (Post post : postRepository.findAllById(distinctPostIds)) {
            postsById.put(Objects.requireNonNull(post.getId()), post);
        }
        return postsById;
    }

    public Map<UUID, String> resolveActorProfileImageUrlByUserId(Map<UUID, User> usersById) {
        if (usersById.isEmpty()) {
            return Collections.emptyMap();
        }

        return userProfileImageResolver.resolve(new ArrayList<>(usersById.values()));
    }

    public String resolveActorProfileImageUrl(User actor, Map<UUID, String> actorProfileImageUrlByUserId) {
        UUID actorId = actor == null ? null : actor.getId();
        String resolvedImageUrl = actorId == null ? null : actorProfileImageUrlByUserId.get(actorId);
        String absoluteImageUrl = absoluteUrl(resolvedImageUrl);
        return UnicodeWhitespace.isBlank(absoluteImageUrl) ? defaultUserThumbnailUrl() : absoluteImageUrl;
    }

    public Map<UUID, String> resolvePostThumbnailUrlByPostId(Map<UUID, Post> postsById) {
        if (postsById.isEmpty()) {
            return Collections.emptyMap();
        }

        List<UUID> postIds = new ArrayList<>(postsById.keySet());
        Map<UUID, List<Attachment>> attachmentsByPostId =
                attachmentService.getConfirmedAttachmentsByReferenceIds(postIds, AttachmentReferenceType.POST);
        Map<UUID, Attachment> thumbnailAttachmentByPostId = new LinkedHashMap<>();
        for (Post post : postsById.values()) {
            UUID postId = Objects.requireNonNull(post.getId());
            List<Attachment> confirmedAttachments = attachmentsByPostId.get(postId);
            List<Attachment> attachments =
                    confirmedAttachments != null ? confirmedAttachments : Collections.emptyList();

            thumbnailAttachmentByPostId.put(postId, postThumbnailResolver.resolve(post, attachments));
        }
        List<Attachment> thumbnailAttachments = thumbnailAttachmentByPostId.values().stream()
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, String> presignedThumbnailUrlByAttachmentId = thumbnailAttachments.isEmpty()
                ? Collections.emptyMap()
                : attachmentService.generatePresignedDownloadUrlMapByAttachments(thumbnailAttachments);

        Map<UUID, String> postThumbnailUrlByPostId = new LinkedHashMap<>();
        for (Post post : postsById.values()) {
            UUID postId = Objects.requireNonNull(post.getId());
            Attachment thumbnailAttachment = thumbnailAttachmentByPostId.get(postId);
            UUID thumbnailAttachmentId = thumbnailAttachment == null ? null : thumbnailAttachment.getId();
            String presignedThumbnailUrl = thumbnailAttachmentId == null
                    ? null
                    : presignedThumbnailUrlByAttachmentId.get(thumbnailAttachmentId);
            String thumbnailUrl = presignedThumbnailUrl != null ? presignedThumbnailUrl : defaultPostThumbnailUrl();
            postThumbnailUrlByPostId.put(postId, thumbnailUrl);
        }
        return postThumbnailUrlByPostId;
    }

    public String defaultPostThumbnailUrl() {
        return absoluteUrl(defaultPostThumbnailUrl);
    }

    public String defaultUserThumbnailUrl() {
        return absoluteUrl(defaultUserThumbnailUrl);
    }

    public String absoluteUrl(String url) {
        String candidate = url == null ? "" : UnicodeWhitespace.trim(url);
        if (UnicodeWhitespace.isBlank(candidate)) {
            return candidate;
        }

        if (candidate.startsWith("http://")) {
            return candidate;
        } else if (candidate.startsWith("https://")) {
            return candidate;
        } else if (candidate.startsWith("/")) {
            int baseUrlEndIndex = baseUrl.length();
            while (baseUrlEndIndex > 0 && baseUrl.charAt(baseUrlEndIndex - 1) == '/') {
                baseUrlEndIndex--;
            }
            return baseUrl.substring(0, baseUrlEndIndex) + candidate;
        } else {
            return candidate;
        }
    }
}
