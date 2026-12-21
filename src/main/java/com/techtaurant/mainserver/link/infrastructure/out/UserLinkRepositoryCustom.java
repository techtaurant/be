package com.techtaurant.mainserver.link.infrastructure.out;

import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface UserLinkRepositoryCustom {
    UserLink save(UserLink userLink);

    UserLink saveAndFlush(UserLink userLink);

    void delete(UserLink userLink);

    void deleteAllInBatch();

    boolean existsById(UUID id);

    int insertIfAbsent(UUID id, UUID userId, UUID linkId);

    long deleteAllByLink(Link link);

    UserLink findByUserIdAndLinkId(UUID userId, UUID linkId);

    List<UserLink> findAllByUserId(UUID userId);

    UserLink findByUserIdAndLinkIdForUpdate(UUID userId, UUID linkId);

    List<UserLink> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds);

    List<UserLink> findFirstSourceByLinkId(UUID linkId, Pageable pageable);
}
