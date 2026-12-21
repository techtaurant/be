package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkViewLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkViewLogRepository extends Repository<LinkViewLog, UUID>, LinkViewLogRepositoryCustom {
    @Override
    LinkViewLog save(LinkViewLog log);

    @Override
    List<LinkViewLog> findAll();

    @Override
    List<UUID> findDistinctLinkIdsByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);
}
