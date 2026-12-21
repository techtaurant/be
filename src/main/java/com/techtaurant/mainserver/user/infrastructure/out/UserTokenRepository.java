package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserToken;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface UserTokenRepository extends Repository<UserToken, UUID>, UserTokenRepositoryCustom {
    @Override
    boolean existsByUserIdAndTokenHashAndUserRole(UUID userId, String tokenHash, UserRole role);

    @Override
    long deleteAllByUserId(UUID userId);
}
