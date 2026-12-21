package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface UserLinkRepository extends Repository<UserLink, UUID>, UserLinkRepositoryCustom {
    @Override
    int insertIfAbsent(UUID id, UUID userId, UUID linkId);

    @Override
    long deleteAllByLink(Link link);
}
