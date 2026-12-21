package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkReadLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkReadLogRepository extends Repository<LinkReadLog, UUID>, LinkReadLogRepositoryCustom {
    @Override
    LinkReadLog save(LinkReadLog log);

    @Override
    void delete(LinkReadLog log);

    @Override
    LinkReadLog findByUserIdAndLinkId(UUID userId, UUID linkId);

    @Override
    boolean existsByUserIdAndLinkId(UUID userId, UUID linkId);

    @Override
    List<LinkReadLog> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);
}
