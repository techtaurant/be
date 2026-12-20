package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserToken;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.List;
import java.util.UUID;

public interface UserTokenRepositoryCustom {
    UserToken saveAndFlush(UserToken userToken);

    long deleteAllByUserId(UUID userId);

    void deleteAllInBatch();

    List<UserToken> findAll();

    long count();

    boolean existsByUserIdAndTokenHashAndUserRole(UUID userId, String tokenHash, UserRole role);
}
