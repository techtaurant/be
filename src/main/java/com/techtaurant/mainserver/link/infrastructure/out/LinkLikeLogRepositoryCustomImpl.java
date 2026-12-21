package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.LinkLikeLog.LINK_LIKE_LOG;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.LinkLikeLogRecord;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.SelectConditionStep;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LinkLikeLogRepositoryCustomImpl implements LinkLikeLogRepository {
    private final DSLContext dsl;

    @Override
    public LinkLikeLog save(LinkLikeLog log) {
        UUID id = log.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            log.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(LINK_LIKE_LOG)
                .set(LINK_LIKE_LOG.ID, id)
                .set(LINK_LIKE_LOG.LINK_ID, requireNotNull(log.getLink().getId()))
                .set(LINK_LIKE_LOG.USER_ID, requireNotNull(log.getUser().getId()))
                .set(LINK_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(LINK_LIKE_LOG.CREATED_AT_UTC, log.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(LINK_LIKE_LOG.UPDATED_AT_UTC, now)
                .onConflict(LINK_LIKE_LOG.ID)
                .doUpdate()
                .set(LINK_LIKE_LOG.IS_LIKED, log.getIsLiked())
                .set(LINK_LIKE_LOG.UPDATED_AT_UTC, now)
                .execute();
        log.setUpdatedAt(now.toInstant());
        return log;
    }

    @Override
    public LinkLikeLog saveAndFlush(LinkLikeLog log) {
        return save(log);
    }

    @Override
    public void delete(LinkLikeLog log) {
        UUID id = log.getId();
        if (id != null) {
            dsl.deleteFrom(LINK_LIKE_LOG).where(LINK_LIKE_LOG.ID.eq(id)).execute();
        }
    }

    @Override
    public int insertIfAbsent(UUID id, UUID linkId, UUID userId, boolean isLiked) {
        return dsl.insertInto(LINK_LIKE_LOG)
                .set(LINK_LIKE_LOG.ID, id)
                .set(LINK_LIKE_LOG.LINK_ID, linkId)
                .set(LINK_LIKE_LOG.USER_ID, userId)
                .set(LINK_LIKE_LOG.IS_LIKED, isLiked)
                .set(LINK_LIKE_LOG.CREATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .set(LINK_LIKE_LOG.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .onConflict(LINK_LIKE_LOG.LINK_ID, LINK_LIKE_LOG.USER_ID)
                .doNothing()
                .execute();
    }

    @Override
    public LinkLikeLog findByLinkIdAndUserId(UUID linkId, UUID userId) {
        LinkLikeLogRecord record = query(linkId, userId).fetchOne();
        return record == null ? null : toLinkLikeLog(record);
    }

    @Override
    public LinkLikeLog findByLinkIdAndUserIdForUpdate(UUID linkId, UUID userId) {
        LinkLikeLogRecord record = query(linkId, userId).forUpdate().fetchOne();
        return record == null ? null : toLinkLikeLog(record);
    }

    @Override
    public List<LinkLikeLog> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(LINK_LIKE_LOG)
                    .where(LINK_LIKE_LOG.USER_ID.eq(userId).and(LINK_LIKE_LOG.LINK_ID.in(linkIds)))
                    .fetch()
                    .map(this::toLinkLikeLog);
        }
    }

    private SelectConditionStep<LinkLikeLogRecord> query(UUID linkId, UUID userId) {
        return dsl.selectFrom(LINK_LIKE_LOG)
                .where(LINK_LIKE_LOG.LINK_ID.eq(linkId).and(LINK_LIKE_LOG.USER_ID.eq(userId)));
    }

    private LinkLikeLog toLinkLikeLog(LinkLikeLogRecord record) {
        LinkLikeLog likeLog = LinkLikeLog.builder()
                .link(linkReference(requireNotNull(record.getLinkId())))
                .user(userReference(requireNotNull(record.getUserId())))
                .isLiked(requireNotNull(record.getIsLiked()))
                .build();
        likeLog.setId(requireNotNull(record.getId()));
        likeLog.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        likeLog.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return likeLog;
    }

    private Link linkReference(UUID linkId) {
        Link link = Link.builder().title("").url("").summary("").build();
        link.setId(linkId);
        return link;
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
}
