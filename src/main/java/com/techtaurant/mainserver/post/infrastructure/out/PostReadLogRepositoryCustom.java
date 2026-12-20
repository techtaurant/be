package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostReadLog;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PostReadLogRepositoryCustom {
    PostReadLog save(PostReadLog log);

    void delete(PostReadLog log);

    void deleteAllInBatch();

    Optional<PostReadLog> findById(UUID id);

    PostReadLog findByPostIdAndUserId(UUID postId, UUID userId);

    boolean existsByPostIdAndUserId(UUID postId, UUID userId);

    List<PostReadLog> findByUserIdAndPostIdIn(UUID userId, List<UUID> postIds);
}
