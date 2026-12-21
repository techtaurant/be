package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.user.dto.UserBanListItemResponse;
import com.techtaurant.mainserver.user.dto.UserBanResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class UserBanService {
    private final UserRepository userRepository;
    private final UserBanRepository userBanRepository;
    private final UserFollowService userFollowService;
    private final UserProfileImageResolver userProfileImageResolver;

    @Transactional
    public UserBanResponse banUser(UUID userId, UUID targetUserId) {
        validateNotSelfBan(userId, targetUserId);

        User user = userRepository.findById(userId).orElseThrow(() -> {
            // @AuthenticationPrincipal로 주입된 userId는 이미 인증된 사용자이므로
            // 정상 플로우에서는 도달 불가. 토큰 유효 기간 내 사용자가 탈퇴한 경우에만 발생.
            return new ApiException(UserStatus.ID_NOT_FOUND);
        });
        User targetUser =
                userRepository.findById(targetUserId).orElseThrow(() -> new ApiException(UserStatus.USER_NOT_FOUND));

        // 이미 차단한 경우 기존 차단 정보를 그대로 반환 (idempotent)
        UserBan existingUserBan = userBanRepository.findByUserIdAndBannedUserId(userId, targetUserId);
        if (existingUserBan != null) {
            userFollowService.deleteMutualFollows(userId, targetUserId);
            return UserBanResponse.from(existingUserBan);
        }

        UserBan userBan;
        try {
            userBan = userBanRepository.save(
                    UserBan.builder().user(user).bannedUser(targetUser).build());
        } catch (DataIntegrityViolationException e) {
            // 동시 요청으로 인한 유니크 제약 위반 시 기존 차단 정보를 반환 (idempotent)
            userBan = Objects.requireNonNull(userBanRepository.findByUserIdAndBannedUserId(userId, targetUserId));
        }

        userFollowService.deleteMutualFollows(userId, targetUserId);

        return UserBanResponse.from(userBan);
    }

    public List<UserBanListItemResponse> getBannedUsers(UUID userId) {
        List<UserBan> userBans = userBanRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        Map<UUID, String> profileImageUrlByUserId = userProfileImageResolver.resolve(
                userBans.stream().map(UserBan::getBannedUser).toList());

        return userBans.stream()
                .map(userBan -> {
                    String resolvedProfileImageUrl =
                            profileImageUrlByUserId.get(userBan.getBannedUser().getId());
                    return UserBanListItemResponse.from(
                            userBan,
                            resolvedProfileImageUrl != null
                                    ? resolvedProfileImageUrl
                                    : userBan.getBannedUser().getFallbackProfileImageUrl());
                })
                .toList();
    }

    public Set<UUID> getBannedUserIds(UUID userId) {
        if (userId == null) {
            // Set.of()는 contains(null)에 NPE를 던지므로, Kotlin emptySet()처럼 null 조회를 허용하는 빈 Set을 쓴다.
            return Collections.emptySet();
        }

        return new HashSet<>(userBanRepository.findBannedUserIdsByUserId(userId));
    }

    @Transactional
    public void unbanUser(UUID userId, UUID targetUserId) {
        validateNotSelfBan(userId, targetUserId);

        UserBan userBan = userBanRepository.findByUserIdAndBannedUserId(userId, targetUserId);
        if (userBan == null) {
            throw new ApiException(UserStatus.USER_BAN_NOT_FOUND);
        }

        userBanRepository.delete(userBan);
    }

    private void validateNotSelfBan(UUID userId, UUID targetUserId) {
        if (userId.equals(targetUserId)) {
            throw new ApiException(UserStatus.CANNOT_BAN_SELF);
        }
    }
}
