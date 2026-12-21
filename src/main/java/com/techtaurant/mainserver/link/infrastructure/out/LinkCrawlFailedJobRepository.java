package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface LinkCrawlFailedJobRepository
        extends Repository<LinkCrawlFailedJob, UUID>, LinkCrawlFailedJobRepositoryCustom {
    @Override
    Optional<LinkCrawlFailedJob> findById(UUID id);

    @Override
    List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(UUID runId);

    @Override
    List<LinkCrawlFailedJob> findAllByLastRunIdAndResolvedAtIsNullOrderByCreatedAtAsc(UUID runId, Pageable pageable);

    @Override
    long countByLastRunIdAndResolvedAtIsNull(UUID runId);

    @Override
    List<LinkCrawlFailedJob> findAllByBatchIdFilteredByResolution(UUID batchId, Boolean resolved);
}
