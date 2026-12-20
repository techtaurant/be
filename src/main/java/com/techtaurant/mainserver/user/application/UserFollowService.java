package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.notification.application.NotificationWriteService;
import com.techtaurant.mainserver.user.dto.UserFollowCountResponse;
import com.techtaurant.mainserver.user.dto.UserFollowListItemResponse;
import com.techtaurant.mainserver.user.dto.UserFollowResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserFollow;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserFollowService {
    private final UserRepository userRepository;
    private final UserFollowRepository userFollowRepository;
    private final UserProfileImageResolver userProfileImageResolver;
    private final NotificationWriteService notificationWriteService;

    @Transactional
    public UserFollowResponse follow(UUID followerId, UUID targetUserId) {
        validateNotSelfFollow(followerId, targetUserId);

        User follower = getUser(followerId, UserStatus.ID_NOT_FOUND);
        User following = getUser(targetUserId, UserStatus.USER_NOT_FOUND);

        UserFollow existingUserFollow = userFollowRepository.findByFollowerIdAndFollowingId(followerId, targetUserId);
        if (existingUserFollow != null) {
            return UserFollowResponse.from(existingUserFollow);
        }

        boolean shouldNotify = false;
        UserFollow userFollow;
        try {
            shouldNotify = true;
            userFollow = userFollowRepository.save(
                    UserFollow.builder().follower(follower).following(following).build());
        } catch (DataIntegrityViolationException e) {
            userFollow = Objects.requireNonNull(
                    userFollowRepository.findByFollowerIdAndFollowingId(followerId, targetUserId));
        }

        if (shouldNotify) {
            notificationWriteService.createFollowNotification(followerId, targetUserId, null);
        }

        return UserFollowResponse.from(userFollow);
    }

    @Transactional
    public void unfollow(UUID followerId, UUID targetUserId) {
        validateNotSelfFollow(followerId, targetUserId);

        UserFollow userFollow = userFollowRepository.findByFollowerIdAndFollowingId(followerId, targetUserId);
        if (userFollow == null) {
            throw new ApiException(UserStatus.USER_FOLLOW_NOT_FOUND);
        }

        userFollowRepository.delete(userFollow);
    }

    @Transactional(readOnly = true)
    public UserFollowCountResponse getFollowCounts(UUID userId) {
        getUser(userId, UserStatus.USER_NOT_FOUND);

        return UserFollowCountResponse.builder()
                .followerCount(userFollowRepository.countByFollowingId(userId))
                .followingCount(userFollowRepository.countByFollowerId(userId))
                .build();
    }

    @Transactional(readOnly = true)
    public List<UserFollowListItemResponse> getFollowings(UUID userId) {
        getUser(userId, UserStatus.USER_NOT_FOUND);

        List<UserFollow> userFollows = userFollowRepository.findAllByFollowerIdOrderByCreatedAtDesc(userId);
        Map<UUID, String> profileImageUrlByUserId = userProfileImageResolver.resolve(
                userFollows.stream().map(UserFollow::getFollowing).toList());

        return userFollows.stream()
                .map(userFollow -> {
                    String resolvedProfileImageUrl = profileImageUrlByUserId.get(
                            userFollow.getFollowing().getId());
                    return UserFollowListItemResponse.fromFollowing(
                            userFollow,
                            resolvedProfileImageUrl != null
                                    ? resolvedProfileImageUrl
                                    : userFollow.getFollowing().getFallbackProfileImageUrl());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserFollowListItemResponse> getFollowers(UUID userId) {
        getUser(userId, UserStatus.USER_NOT_FOUND);

        List<UserFollow> userFollows = userFollowRepository.findAllByFollowingIdOrderByCreatedAtDesc(userId);
        Map<UUID, String> profileImageUrlByUserId = userProfileImageResolver.resolve(
                userFollows.stream().map(UserFollow::getFollower).toList());

        return userFollows.stream()
                .map(userFollow -> {
                    String resolvedProfileImageUrl =
                            profileImageUrlByUserId.get(userFollow.getFollower().getId());
                    return UserFollowListItemResponse.fromFollower(
                            userFollow,
                            resolvedProfileImageUrl != null
                                    ? resolvedProfileImageUrl
                                    : userFollow.getFollower().getFallbackProfileImageUrl());
                })
                .toList();
    }

    @Transactional
    public void deleteMutualFollows(UUID firstUserId, UUID secondUserId) {
        if (firstUserId.equals(secondUserId)) {
            return;
        }

        userFollowRepository.deleteMutualFollows(firstUserId, secondUserId);
    }

    private User getUser(UUID userId, UserStatus status) {
        return userRepository.findById(userId).orElseThrow(() -> new ApiException(status));
    }

    private void validateNotSelfFollow(UUID followerId, UUID targetUserId) {
        if (followerId.equals(targetUserId)) {
            throw new ApiException(UserStatus.CANNOT_FOLLOW_SELF);
        }
    }
}
