package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserFollow;
import java.util.List;
import java.util.UUID;

public interface UserFollowRepositoryCustom {
    UserFollow save(UserFollow userFollow);

    void delete(UserFollow userFollow);

    void deleteAllInBatch();

    int deleteMutualFollows(UUID firstUserId, UUID secondUserId);

    UserFollow findByFollowerIdAndFollowingId(UUID followerId, UUID followingId);

    long countByFollowerId(UUID followerId);

    long countByFollowingId(UUID followingId);

    List<UserFollow> findAllByFollowerIdOrderByCreatedAtDesc(UUID followerId);

    List<UserFollow> findAllByFollowingIdOrderByCreatedAtDesc(UUID followingId);

    List<UUID> findFollowerIdsByFollowingId(UUID followingId);
}
