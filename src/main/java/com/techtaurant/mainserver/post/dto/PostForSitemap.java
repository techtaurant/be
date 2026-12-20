package com.techtaurant.mainserver.post.dto;

import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostForSitemap {
    @NonNull
    UUID id;

    @NonNull
    Instant updatedAt;
}
