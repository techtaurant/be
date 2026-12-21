package com.techtaurant.mainserver.post.entity;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.post.enums.TagStatus;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

public interface TaggedContent {
    int MAX_TAG_COUNT = 10;

    Set<Tag> getTags();

    void setTags(Set<Tag> tags);

    default void replaceTags(Collection<Tag> tags) {
        validateTagCount(tags);
        setTags(new LinkedHashSet<>(tags));
    }

    default void validateTagCount() {
        validateTagCount(getTags());
    }

    static void validateTagCount(Collection<Tag> tags) {
        if (tags.size() > MAX_TAG_COUNT) {
            throw new ApiException(TagStatus.TAG_COUNT_EXCEEDED);
        }
    }

    static void validateTagNameCount(Collection<String> tagNames) {
        if (tagNames.size() > MAX_TAG_COUNT) {
            throw new ApiException(TagStatus.TAG_COUNT_EXCEEDED);
        }
    }
}
