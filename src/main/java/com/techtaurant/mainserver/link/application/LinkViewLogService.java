package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.util.DateUtils;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkViewLog;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkViewLogRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LinkViewLogService {
    private final LinkViewLogRepository linkViewLogRepository;
    private final LinkRepository linkRepository;
    private final UserRepository userRepository;
    private final LinkDailyStatsService linkDailyStatsService;

    @Transactional
    public void recordView(UUID linkId, UUID userId, String ipAddress, String userAgent) {
        Link link = linkRepository.findById(linkId).orElseThrow(() -> new ApiException(LinkStatus.LINK_NOT_FOUND));

        User user = userId == null ? null : userRepository.findById(userId).orElse(null);

        LinkViewLog savedViewLog = linkViewLogRepository.save(LinkViewLog.builder()
                .link(link)
                .user(user)
                .ipAddress(ipAddress)
                .userAgent(userAgent)
                .build());

        linkRepository.incrementViewCount(linkId);
        linkDailyStatsService.incrementViewCount(linkId, DateUtils.toUtcDate(savedViewLog.getCreatedAt()));
    }
}
