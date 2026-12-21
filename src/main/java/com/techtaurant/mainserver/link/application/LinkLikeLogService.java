package com.techtaurant.mainserver.link.application;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkLikeLogRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LinkLikeLogService {
    private final LinkLikeLogRepository linkLikeLogRepository;
    private final LinkRepository linkRepository;
    private final UserRepository userRepository;
    private final LinkDailyStatsService linkDailyStatsService;

    @Transactional
    public void recordLike(UUID linkId, UUID userId, LikeStatus likeStatus) {
        linkRepository.findById(linkId).orElseThrow(() -> new ApiException(LinkStatus.LINK_NOT_FOUND));

        userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.ID_NOT_FOUND));

        LinkLikeLog existingLog = linkLikeLogRepository.findByLinkIdAndUserIdForUpdate(linkId, userId);
        LocalDate eventStatDate = DateUtils.today();

        if (existingLog != null) {
            applyExistingLogChange(existingLog, linkId, likeStatus, eventStatDate);
        } else {
            switch (likeStatus) {
                case NONE -> {}
                case LIKE -> insertLogIfAbsent(linkId, userId, likeStatus, true, eventStatDate);
                case DISLIKE -> insertLogIfAbsent(linkId, userId, likeStatus, false, eventStatDate);
            }
        }
    }

    private void applyExistingLogChange(
            LinkLikeLog existingLog, UUID linkId, LikeStatus likeStatus, LocalDate eventStatDate) {
        boolean previousIsLiked = existingLog.getIsLiked();

        switch (likeStatus) {
            case NONE -> {
                linkLikeLogRepository.delete(existingLog);
                updateLikeCount(linkId, !previousIsLiked, eventStatDate);
            }
            case LIKE -> {
                if (!previousIsLiked) {
                    existingLog.setIsLiked(true);
                    linkLikeLogRepository.save(existingLog);
                    updateLikeCount(linkId, true, eventStatDate);
                    updateLikeCount(linkId, true, eventStatDate);
                }
            }
            case DISLIKE -> {
                if (previousIsLiked) {
                    existingLog.setIsLiked(false);
                    linkLikeLogRepository.save(existingLog);
                    updateLikeCount(linkId, false, eventStatDate);
                    updateLikeCount(linkId, false, eventStatDate);
                }
            }
        }
    }

    private void insertLogIfAbsent(
            UUID linkId, UUID userId, LikeStatus likeStatus, boolean isLiked, LocalDate eventStatDate) {
        int inserted = linkLikeLogRepository.insertIfAbsent(UuidCreator.getTimeOrderedEpoch(), linkId, userId, isLiked);

        if (inserted == 1) {
            updateLikeCount(linkId, isLiked, eventStatDate);
        } else {
            LinkLikeLog existingLog = linkLikeLogRepository.findByLinkIdAndUserIdForUpdate(linkId, userId);
            if (existingLog != null) {
                applyExistingLogChange(existingLog, linkId, likeStatus, eventStatDate);
            }
        }
    }

    private void updateLikeCount(UUID linkId, boolean increment, LocalDate statDate) {
        if (increment) {
            linkRepository.incrementLikeCount(linkId);
            linkDailyStatsService.incrementLikeCount(linkId, statDate);
        } else {
            linkRepository.decrementLikeCount(linkId);
            linkDailyStatsService.decrementLikeCount(linkId, statDate);
        }
    }
}
