package com.techtaurant.mainserver.user.infrastructure.out;

import com.techtaurant.mainserver.user.entity.UserBan;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface UserBanRepository extends Repository<UserBan, UUID>, UserBanRepositoryCustom {
    @Override
    UserBan findByUserIdAndBannedUserId(UUID userId, UUID bannedUserId);

    @Override
    List<UserBan> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    @Override
    List<UUID> findBannedUserIdsByUserId(UUID userId);
}
