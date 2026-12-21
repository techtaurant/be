package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkViewLog.LINK_VIEW_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkViewLogRecord;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkViewLog;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkViewLogRepositoryCustomImpl implements LinkViewLogRepository {
    private final DSLContext dsl;

    @Override
    public LinkViewLog save(LinkViewLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        User user = log.getUser();
        UUID userId = user == null ? null : user.getId();
        dsl.insertInto(LINK_VIEW_LOG)
                .set(LINK_VIEW_LOG.ID, id)
                .set(LINK_VIEW_LOG.LINK_ID, requireNotNull(log.getLink().getId()))
                .set(LINK_VIEW_LOG.USER_ID, userId)
                .set(LINK_VIEW_LOG.IP_ADDRESS, log.getIpAddress())
                .set(LINK_VIEW_LOG.USER_AGENT, log.getUserAgent())
                .set(LINK_VIEW_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_VIEW_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public List<LinkViewLog> findAll() {
        return dsl.selectFrom(LINK_VIEW_LOG).fetch().map(this::toLinkViewLog);
    }

    @Override
    public List<UUID> findDistinctLinkIdsByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl
                    .selectDistinct(LINK_VIEW_LOG.LINK_ID)
                    .from(LINK_VIEW_LOG)
                    .where(LINK_VIEW_LOG.USER_ID.eq(userId).and(LINK_VIEW_LOG.LINK_ID.in(linkIds)))
                    .fetch(LINK_VIEW_LOG.LINK_ID)
                    .stream()
                    .filter(Objects::nonNull)
                    .toList();
        }
    }

    private LinkViewLog toLinkViewLog(LinkViewLogRecord record) {
        Link link = Link.builder().title("").url("").summary("").build();
        link.setId(requireNotNull(record.getLinkId()));
        UUID userId = record.getUserId();
        User user = null;
        if (userId != null) {
            user = User.builder()
                    .name("")
                    .email("")
                    .provider(OAuthProvider.GOOGLE)
                    .identifier("")
                    .role(UserRole.USER)
                    .profileImageUrl("")
                    .build();
            user.setId(userId);
        }
        LinkViewLog viewLog = LinkViewLog.builder()
                .link(link)
                .user(user)
                .ipAddress(record.getIpAddress())
                .userAgent(record.getUserAgent())
                .build();
        viewLog.setId(requireNotNull(record.getId()));
        viewLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        viewLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return viewLog;
    }
}
