package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkReadLog;
import com.techtaurant.mainserver.link.enums.LinkStatus;
import com.techtaurant.mainserver.link.infrastructure.out.LinkReadLogRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LinkReadLogService {
    private final LinkReadLogRepository linkReadLogRepository;
    private final LinkRepository linkRepository;
    private final UserRepository userRepository;

    @Transactional
    public void toggleReadStatus(UUID linkId, UUID userId, boolean isRead) {
        Link link = linkRepository.findById(linkId).orElseThrow(() -> new ApiException(LinkStatus.LINK_NOT_FOUND));
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(UserStatus.USER_NOT_FOUND));
        LinkReadLog existingLog = linkReadLogRepository.findByUserIdAndLinkId(userId, linkId);

        if (isRead) {
            if (existingLog == null) {
                linkReadLogRepository.save(
                        LinkReadLog.builder().user(user).link(link).build());
            }
        } else {
            if (existingLog != null) {
                linkReadLogRepository.delete(existingLog);
            }
        }
    }
}
