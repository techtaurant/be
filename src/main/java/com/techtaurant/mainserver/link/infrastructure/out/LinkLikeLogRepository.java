package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkLikeLogRepository extends Repository<LinkLikeLog, UUID>, LinkLikeLogRepositoryCustom {
    @Override
    LinkLikeLog save(LinkLikeLog log);

    @Override
    LinkLikeLog saveAndFlush(LinkLikeLog log);

    @Override
    void delete(LinkLikeLog log);

    @Override
    int insertIfAbsent(UUID id, UUID linkId, UUID userId, boolean isLiked);
}
