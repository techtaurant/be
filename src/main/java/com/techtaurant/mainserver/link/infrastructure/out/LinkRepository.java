package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.Link;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface LinkRepository extends Repository<Link, UUID>, LinkRepositoryCustom {
    @Override
    Link save(Link link);

    @Override
    Link saveAndFlush(Link link);

    @Override
    void delete(Link link);

    @Override
    void deleteAll();

    @Override
    void deleteAllInBatch();

    @Override
    List<Link> findAll();

    @Override
    Optional<Link> findById(UUID id);

    @Override
    boolean existsById(UUID id);

    @Override
    Link findByUrl(String url);

    @Override
    Link findByIdWithTags(UUID linkId);

    @Override
    List<Link> findAllWithTags();

    @Override
    List<Link> findAllByConnectedUserIdWithTags(UUID companyUserId);

    @Override
    void incrementViewCount(UUID linkId);

    @Override
    void incrementLikeCount(UUID linkId);

    @Override
    void decrementLikeCount(UUID linkId);

    @Override
    List<Link> findAllByIdInWithTags(List<UUID> linkIds);
}
