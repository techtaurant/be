package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserBan;
import java.util.List;
import java.util.UUID;

public interface UserBanRepositoryCustom {
    UserBan save(UserBan userBan);

    void delete(UserBan userBan);

    void deleteAllInBatch();

    UserBan findByUserIdAndBannedUserId(UUID userId, UUID bannedUserId);

    List<UserBan> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<UUID> findBannedUserIdsByUserId(UUID userId);
}
