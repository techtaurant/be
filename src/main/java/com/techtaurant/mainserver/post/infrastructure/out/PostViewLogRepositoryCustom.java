package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.PostViewLog;
import java.util.List;
import java.util.UUID;

public interface PostViewLogRepositoryCustom {
    PostViewLog save(PostViewLog log);

    List<UUID> findDistinctPostIdsByUserIdAndPostIdIn(UUID userId, List<UUID> postIds);
}
