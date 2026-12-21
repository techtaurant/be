package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserFollow;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface UserFollowRepository extends Repository<UserFollow, UUID>, UserFollowRepositoryCustom {
    @Override
    UserFollow findByFollowerIdAndFollowingId(UUID followerId, UUID followingId);

    @Override
    long countByFollowerId(UUID followerId);

    @Override
    long countByFollowingId(UUID followingId);

    @Override
    List<UserFollow> findAllByFollowerIdOrderByCreatedAtDesc(UUID followerId);

    @Override
    List<UserFollow> findAllByFollowingIdOrderByCreatedAtDesc(UUID followingId);

    @Override
    List<UUID> findFollowerIdsByFollowingId(UUID followingId);

    @Override
    int deleteMutualFollows(UUID firstUserId, UUID secondUserId);
}
