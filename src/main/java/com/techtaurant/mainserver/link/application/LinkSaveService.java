package com.techtaurant.mainserver.link.application;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LinkSaveService {
    private final UserLinkRepository userLinkRepository;
    private final LinkRepository linkRepository;
    private final UserRepository userRepository;
    private final LinkDailyStatsService linkDailyStatsService;

    @Transactional
    public void save(UUID linkId, UUID userId) {
        linkRepository.findById(linkId).orElseThrow(() -> new ApiException(LinkStatus.LINK_NOT_FOUND));
        userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.USER_NOT_FOUND));

        int inserted = userLinkRepository.insertIfAbsent(UuidCreator.getTimeOrderedEpoch(), userId, linkId);
        if (inserted == 1) {
            linkDailyStatsService.incrementSaveCount(linkId, DateUtils.today());
        }
    }

    @Transactional
    public void unsave(UUID linkId, UUID userId) {
        UserLink existingRelation = userLinkRepository.findByUserIdAndLinkIdForUpdate(userId, linkId);
        if (existingRelation != null) {
            LocalDate statDate = DateUtils.toUtcDate(existingRelation.getCreatedAt());
            userLinkRepository.delete(existingRelation);
            linkDailyStatsService.decrementSaveCount(linkId, statDate);
        }
    }
}
