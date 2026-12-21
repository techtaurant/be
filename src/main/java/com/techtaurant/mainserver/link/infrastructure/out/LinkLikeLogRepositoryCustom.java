package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import java.util.List;
import java.util.UUID;

public interface LinkLikeLogRepositoryCustom {
    LinkLikeLog save(LinkLikeLog log);

    LinkLikeLog saveAndFlush(LinkLikeLog log);

    void delete(LinkLikeLog log);

    int insertIfAbsent(UUID id, UUID linkId, UUID userId, boolean isLiked);

    LinkLikeLog findByLinkIdAndUserId(UUID linkId, UUID userId);

    LinkLikeLog findByLinkIdAndUserIdForUpdate(UUID linkId, UUID userId);

    List<LinkLikeLog> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);
}
