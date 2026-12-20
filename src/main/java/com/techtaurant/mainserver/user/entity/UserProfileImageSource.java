package com.techtaurant.mainserver.user.entity;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

public sealed interface UserProfileImageSource
        permits UserProfileImageSource.ServiceAttachment, UserProfileImageSource.Url {
    @Value
    @Builder(toBuilder = true)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    static final class ServiceAttachment implements UserProfileImageSource {
        @NonNull
        UUID attachmentId;
    }

    @Value
    @Builder(toBuilder = true)
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Url implements UserProfileImageSource {
        @NonNull
        String url;
    }
}
