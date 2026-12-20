package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostLikeLog;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PostLikeLogRepositoryCustom {
    PostLikeLog save(PostLikeLog log);

    void delete(PostLikeLog log);

    void deleteAllInBatch();

    Optional<PostLikeLog> findById(UUID id);

    PostLikeLog findByPostIdAndUserId(UUID postId, UUID userId);

    PostLikeLog findByPostIdAndUserIdForUpdate(UUID postId, UUID userId);

    List<PostLikeLog> findByUserIdAndPostIdIn(UUID userId, List<UUID> postIds);
}
