package com.techtaurant.mainserver.post.infrastructure.out;

import java.time.Instant;
import java.util.UUID;

public interface TagWithPostCountProjection {
    UUID getId();

    String getName();

    Instant getCreatedAt();

    Instant getUpdatedAt();

    long getPostCount();
}
