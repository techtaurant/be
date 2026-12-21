package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.Tag;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TagRepositoryCustom {
    Tag save(Tag tag);

    Tag saveAndFlush(Tag tag);

    Optional<Tag> findById(UUID id);

    Tag findByName(String name);

    List<Tag> findByNameIn(Collection<String> names);

    List<TagWithPostCountProjection> findAllWithPostCount(String name, int limit);

    List<TagWithPostCountProjection> findAllWithPostCountAfterCursor(
            String name, long lastPostCount, UUID lastTagId, int limit);
}
