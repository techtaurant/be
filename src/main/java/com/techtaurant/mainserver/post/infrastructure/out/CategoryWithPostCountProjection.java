package com.techtaurant.mainserver.post.infrastructure.out;

import java.util.UUID;

public interface CategoryWithPostCountProjection {
    UUID getId();

    String getName();

    String getPath();

    int getDepth();

    UUID getParentId();

    long getPostCount();
}
