package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkReadLog;
import java.util.List;
import java.util.UUID;

public interface LinkReadLogRepositoryCustom {
    LinkReadLog save(LinkReadLog log);

    void delete(LinkReadLog log);

    LinkReadLog findByUserIdAndLinkId(UUID userId, UUID linkId);

    boolean existsByUserIdAndLinkId(UUID userId, UUID linkId);

    List<LinkReadLog> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);
}
