package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.LinkCrawlRun;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkCrawlRunRepository extends Repository<LinkCrawlRun, UUID>, LinkCrawlRunRepositoryCustom {
    @Override
    LinkCrawlRun save(LinkCrawlRun run);

    @Override
    Optional<LinkCrawlRun> findById(UUID id);

    @Override
    boolean existsById(UUID id);
}
