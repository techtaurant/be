package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LinkCrawlRunRepositoryCustom {
    LinkCrawlRun save(LinkCrawlRun run);

    Optional<LinkCrawlRun> findById(UUID id);

    boolean existsById(UUID id);

    List<LinkCrawlRun> findAllByBatchIdOrderByStartedAtDesc(UUID batchId);

    List<LinkCrawlRun> findAllByIdIn(Collection<UUID> ids);

    void markCarriedOver(UUID runId);
}
