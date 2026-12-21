package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.post.entity.Tag;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class LinkTagResolver {
    private final List<String> tagNames;
    private final Function<Collection<String>, Set<Tag>> resolveTags;

    private Set<Tag> resolvedTags;

    public Set<Tag> resolve() {
        if (tagNames.isEmpty()) {
            return Collections.emptySet();
        }
        if (resolvedTags != null) {
            return resolvedTags;
        }
        Set<Tag> newlyResolvedTags = resolveTags.apply(tagNames);
        resolvedTags = newlyResolvedTags;
        return newlyResolvedTags;
    }
}
