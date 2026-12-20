package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.post.entity.Post;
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
public class PostWithSortValue {
    @NonNull
    Post post;

    long sortValue;

    public UUID getId() {
        return post.getId();
    }
}
