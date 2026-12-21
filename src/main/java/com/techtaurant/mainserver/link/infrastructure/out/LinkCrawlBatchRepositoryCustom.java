package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlBatch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LinkCrawlBatchRepositoryCustom {
    LinkCrawlBatch save(LinkCrawlBatch batch);

    LinkCrawlBatch saveAndFlush(LinkCrawlBatch batch);

    List<LinkCrawlBatch> findAll();

    Optional<LinkCrawlBatch> findById(UUID id);

    boolean existsById(UUID id);

    List<LinkCrawlBatch> findAllByCompanyUserId(UUID companyUserId);

    List<LinkCrawlBatch> findAllByActiveTrue();
}
