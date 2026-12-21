package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkCrawlBatchRepository extends Repository<LinkCrawlBatch, UUID>, LinkCrawlBatchRepositoryCustom {
    @Override
    LinkCrawlBatch save(LinkCrawlBatch batch);

    @Override
    LinkCrawlBatch saveAndFlush(LinkCrawlBatch batch);

    @Override
    List<LinkCrawlBatch> findAll();

    @Override
    Optional<LinkCrawlBatch> findById(UUID id);

    @Override
    boolean existsById(UUID id);
}
