package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.user.dto.UserProfileImageResponse;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class UserProfileImageReadService {
    private final UserRepository userRepository;
    private final UserProfileImageResolver userProfileImageResolver;

    public List<UserProfileImageResponse> getUserProfileImages(List<UUID> userIds) {
        List<UUID> normalizedUserIds = new ArrayList<>(new LinkedHashSet<>(userIds));
        if (normalizedUserIds.isEmpty()) {
            return List.of();
        }

        Map<UUID, User> userById = new LinkedHashMap<>();
        for (User user : userRepository.findAllById(normalizedUserIds)) {
            userById.put(Objects.requireNonNull(user.getId()), user);
        }
        List<User> users = normalizedUserIds.stream()
                .map(userById::get)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, String> profileImageUrlByUserId = userProfileImageResolver.resolve(users);

        return users.stream()
                .map(user -> {
                    UUID userId = Objects.requireNonNull(user.getId());
                    String resolvedProfileImageUrl = profileImageUrlByUserId.get(userId);
                    return UserProfileImageResponse.builder()
                            .userId(userId)
                            .authorName(user.getName())
                            .profileImageUrl(
                                    resolvedProfileImageUrl != null
                                            ? resolvedProfileImageUrl
                                            : user.getFallbackProfileImageUrl())
                            .build();
                })
                .toList();
    }
}
