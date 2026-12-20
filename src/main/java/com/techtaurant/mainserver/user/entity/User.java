package com.techtaurant.mainserver.user.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class User extends EntityBase {
    @NonNull
    private String name;

    @NonNull
    private String email;

    @NonNull
    private OAuthProvider provider;

    @NonNull
    private String identifier;

    @NonNull
    private UserRole role;

    @NonNull
    private String profileImageUrl;

    private UUID serviceProfileImageAttachmentId;

    public UserProfileImageSource getProfileImageSource() {
        if (serviceProfileImageAttachmentId != null) {
            return UserProfileImageSource.ServiceAttachment.builder()
                    .attachmentId(serviceProfileImageAttachmentId)
                    .build();
        }
        return UserProfileImageSource.Url.builder().url(profileImageUrl).build();
    }

    public String getFallbackProfileImageUrl() {
        return profileImageUrl;
    }
}
