package com.techtaurant.mainserver.user.application;

import com.techtaurant.mainserver.user.dto.UserResponse;
import com.techtaurant.mainserver.user.entity.User;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UserResponseAssembler {
    private final UserProfileImageResolver userProfileImageResolver;

    public UserResponse assemble(User user) {
        return assemble(List.of(user)).iterator().next();
    }

    public List<UserResponse> assemble(List<User> users) {
        if (users.isEmpty()) {
            return List.of();
        }

        Map<UUID, String> profileImageUrlByUserId = userProfileImageResolver.resolve(users);

        return users.stream()
                .map(user -> {
                    UUID userId = user.getId();
                    String resolvedProfileImageUrl = userId != null ? profileImageUrlByUserId.get(userId) : null;
                    String profileImageUrl = resolvedProfileImageUrl != null
                            ? resolvedProfileImageUrl
                            : user.getFallbackProfileImageUrl();
                    return UserResponse.from(user, profileImageUrl);
                })
                .toList();
    }
}
