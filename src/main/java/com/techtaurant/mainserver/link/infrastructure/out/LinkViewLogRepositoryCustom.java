package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkViewLog;
import java.util.List;
import java.util.UUID;

public interface LinkViewLogRepositoryCustom {
    LinkViewLog save(LinkViewLog log);

    List<LinkViewLog> findAll();

    List<UUID> findDistinctLinkIdsByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);
}
