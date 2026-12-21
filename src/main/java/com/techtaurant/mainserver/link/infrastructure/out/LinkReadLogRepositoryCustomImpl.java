package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkReadLog.LINK_READ_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkReadLogRecord;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkReadLog;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkReadLogRepositoryCustomImpl implements LinkReadLogRepository {
    private final DSLContext dsl;

    @Override
    public LinkReadLog save(LinkReadLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_READ_LOG)
                .set(LINK_READ_LOG.ID, id)
                .set(LINK_READ_LOG.USER_ID, requireNotNull(log.getUser().getId()))
                .set(LINK_READ_LOG.LINK_ID, requireNotNull(log.getLink().getId()))
                .set(LINK_READ_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_READ_LOG.UPDATED_AT_UTC, now)
                .onConflict(LINK_READ_LOG.ID)
                .doUpdate()
                .set(LINK_READ_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public void delete(LinkReadLog log) {
        UUID id = log.getId();
        if (id != null) {
            dsl.deleteFrom(LINK_READ_LOG).where(LINK_READ_LOG.ID.eq(id)).execute();
        }
    }

    @Override
    public LinkReadLog findByUserIdAndLinkId(UUID userId, UUID linkId) {
        return flushThen(() -> {
            LinkReadLogRecord record = dsl.selectFrom(LINK_READ_LOG)
                    .where(LINK_READ_LOG.USER_ID.eq(userId).and(LINK_READ_LOG.LINK_ID.eq(linkId)))
                    .fetchOne();
            return record == null ? null : toLinkReadLog(record);
        });
    }

    @Override
    public boolean existsByUserIdAndLinkId(UUID userId, UUID linkId) {
        return flushThen(() ->
                dsl.fetchExists(LINK_READ_LOG, LINK_READ_LOG.USER_ID.eq(userId).and(LINK_READ_LOG.LINK_ID.eq(linkId))));
    }

    @Override
    public List<LinkReadLog> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return flushThen(() -> dsl.selectFrom(LINK_READ_LOG)
                    .where(LINK_READ_LOG.USER_ID.eq(userId).and(LINK_READ_LOG.LINK_ID.in(linkIds)))
                    .fetch()
                    .map(this::toLinkReadLog));
        }
    }

    private <T> T flushThen(Supplier<T> query) {
        return query.get();
    }

    private LinkReadLog toLinkReadLog(LinkReadLogRecord record) {
        LinkReadLog readLog = LinkReadLog.builder()
                .user(userReference(requireNotNull(record.getUserId())))
                .link(linkReference(requireNotNull(record.getLinkId())))
                .build();
        readLog.setId(requireNotNull(record.getId()));
        readLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        readLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return readLog;
    }

    private User userReference(UUID userId) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(userId);
        return user;
    }

    private Link linkReference(UUID linkId) {
        Link link = Link.builder().title("").url("").summary("").build();
        link.setId(linkId);
        return link;
    }
}
