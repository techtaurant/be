package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.attachment.application.AttachmentService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserProfileImageSource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class UserProfileImageResolver {
    private final AttachmentService attachmentService;
    private final String defaultUserThumbnailUrl;
    private final String baseUrl;

    public UserProfileImageResolver(
            AttachmentService attachmentService,
            @Value("${app.default-user-thumbnail-url:/static/images/user-thumbnail.png}")
                    String defaultUserThumbnailUrl,
            @Value("${swagger.base-url:http://localhost:8080}") String baseUrl) {
        this.attachmentService = attachmentService;
        this.defaultUserThumbnailUrl = defaultUserThumbnailUrl;
        this.baseUrl = baseUrl;
    }

    public String resolve(User user) {
        UUID userId = user.getId();
        if (userId == null) {
            return fallbackProfileImageUrl(user);
        }
        String profileImageUrl = resolve(List.of(user)).get(userId);
        return profileImageUrl != null ? profileImageUrl : fallbackProfileImageUrl(user);
    }

    public Map<UUID, String> resolve(List<User> users) {
        List<User> persistedUsers =
                users.stream().filter(user -> user.getId() != null).toList();
        if (persistedUsers.isEmpty()) {
            // Map.of()는 null 키 조회에 NPE를 던지므로, Kotlin emptyMap()처럼 null 키 조회가 null을 돌려주는 빈 Map을 쓴다.
            return Collections.emptyMap();
        }

        List<UUID> userIds = persistedUsers.stream()
                .map(User::getId)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, List<Attachment>> attachmentsByUserId =
                attachmentService.getConfirmedAttachmentsByReferenceIds(userIds, AttachmentReferenceType.USER);
        Map<UUID, String> presignedUrlByAttachmentId = attachmentService.generatePresignedDownloadUrlMapByAttachments(
                attachmentsByUserId.values().stream().flatMap(List::stream).toList());

        Map<UUID, String> profileImageUrlByUserId = new LinkedHashMap<>();
        for (User user : persistedUsers) {
            profileImageUrlByUserId.put(
                    Objects.requireNonNull(user.getId()), resolve(user, presignedUrlByAttachmentId));
        }
        return profileImageUrlByUserId;
    }

    private String resolve(User user, Map<UUID, String> presignedUrlByAttachmentId) {
        UserProfileImageSource source = user.getProfileImageSource();
        if (source instanceof UserProfileImageSource.ServiceAttachment serviceAttachment) {
            String presignedUrl = presignedUrlByAttachmentId.get(serviceAttachment.getAttachmentId());
            return presignedUrl != null ? presignedUrl : fallbackProfileImageUrl(user);
        } else {
            UserProfileImageSource.Url urlSource = (UserProfileImageSource.Url) source;
            return normalizeProfileImageUrl(urlSource.getUrl());
        }
    }

    private String fallbackProfileImageUrl(User user) {
        return normalizeProfileImageUrl(user.getFallbackProfileImageUrl());
    }

    private String normalizeProfileImageUrl(String url) {
        String candidate = UnicodeWhitespace.trim(url);
        if (UnicodeWhitespace.isBlank(candidate)) {
            return defaultUserThumbnailUrl();
        }

        return absoluteUrl(candidate);
    }

    private String defaultUserThumbnailUrl() {
        return absoluteUrl(defaultUserThumbnailUrl);
    }

    private String absoluteUrl(String url) {
        if (url.startsWith("http://")) {
            return url;
        } else if (url.startsWith("https://")) {
            return url;
        } else if (url.startsWith("/")) {
            int baseUrlEndIndex = baseUrl.length();
            while (baseUrlEndIndex > 0 && baseUrl.charAt(baseUrlEndIndex - 1) == '/') {
                baseUrlEndIndex--;
            }
            return baseUrl.substring(0, baseUrlEndIndex) + url;
        } else {
            return url;
        }
    }
}
