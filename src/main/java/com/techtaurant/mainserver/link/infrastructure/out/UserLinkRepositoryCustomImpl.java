package com.techtaurant.mainserver.link.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.UserLinks.USER_LINKS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.records.UserLinksRecord;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.SelectConditionStep;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class UserLinkRepositoryCustomImpl implements UserLinkRepository {
    private final DSLContext dsl;

    @Override
    public UserLink save(UserLink userLink) {
        UUID id = userLink.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            userLink.setId(id);
        }
        Instant now = Instant.now();
        dsl.insertInto(USER_LINKS)
                .set(USER_LINKS.ID, id)
                .set(USER_LINKS.USER_ID, requireNotNull(userLink.getUser().getId()))
                .set(USER_LINKS.LINK_ID, requireNotNull(userLink.getLink().getId()))
                .set(USER_LINKS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .set(USER_LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(USER_LINKS.ID)
                .doUpdate()
                .set(USER_LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute();
        userLink.setCreatedAt(now);
        userLink.setUpdatedAt(now);
        return userLink;
    }

    @Override
    public UserLink saveAndFlush(UserLink userLink) {
        return save(userLink);
    }

    @Override
    public void delete(UserLink userLink) {
        UUID id = userLink.getId();
        if (id != null) {
            dsl.deleteFrom(USER_LINKS).where(USER_LINKS.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(USER_LINKS).execute();
    }

    @Override
    public boolean existsById(UUID id) {
        return dsl.fetchExists(USER_LINKS, USER_LINKS.ID.eq(id));
    }

    @Override
    public int insertIfAbsent(UUID id, UUID userId, UUID linkId) {
        return dsl.insertInto(USER_LINKS)
                .set(USER_LINKS.ID, id)
                .set(USER_LINKS.USER_ID, userId)
                .set(USER_LINKS.LINK_ID, linkId)
                .set(USER_LINKS.CREATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .set(USER_LINKS.UPDATED_AT_UTC, Instant.now().atOffset(ZoneOffset.UTC))
                .onConflict(USER_LINKS.USER_ID, USER_LINKS.LINK_ID)
                .doNothing()
                .execute();
    }

    @Override
    public long deleteAllByLink(Link link) {
        return (long) dsl.deleteFrom(USER_LINKS)
                .where(USER_LINKS.LINK_ID.eq(requireNotNull(link.getId())))
                .execute();
    }

    @Override
    public UserLink findByUserIdAndLinkId(UUID userId, UUID linkId) {
        UserLinksRecord record = query(userId, linkId).fetchOne();
        return record == null ? null : toUserLink(record);
    }

    @Override
    public List<UserLink> findAllByUserId(UUID userId) {
        return dsl.selectFrom(USER_LINKS)
                .where(USER_LINKS.USER_ID.eq(userId))
                .fetch()
                .map(this::toUserLink);
    }

    @Override
    public UserLink findByUserIdAndLinkIdForUpdate(UUID userId, UUID linkId) {
        UserLinksRecord record = query(userId, linkId).forUpdate().fetchOne();
        return record == null ? null : toUserLink(record);
    }

    @Override
    public List<UserLink> findByUserIdAndLinkIdIn(UUID userId, List<UUID> linkIds) {
        if (linkIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return dsl.selectFrom(USER_LINKS)
                    .where(USER_LINKS.USER_ID.eq(userId).and(USER_LINKS.LINK_ID.in(linkIds)))
                    .fetch()
                    .map(this::toUserLink);
        }
    }

    @Override
    public List<UserLink> findFirstSourceByLinkId(UUID linkId, Pageable pageable) {
        return dsl.selectFrom(USER_LINKS)
                .where(USER_LINKS.LINK_ID.eq(linkId))
                .orderBy(USER_LINKS.CREATED_AT_UTC.asc(), USER_LINKS.ID.asc())
                .limit(pageable.getPageSize())
                .offset(pageable.getOffset())
                .fetch()
                .map(this::toUserLink);
    }

    private SelectConditionStep<UserLinksRecord> query(UUID userId, UUID linkId) {
        return dsl.selectFrom(USER_LINKS).where(USER_LINKS.USER_ID.eq(userId).and(USER_LINKS.LINK_ID.eq(linkId)));
    }

    private UserLink toUserLink(UserLinksRecord record) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(requireNotNull(record.getUserId()));
        Link link = Link.builder()
                .title("")
                .url("https://reference.invalid")
                .summary("")
                .build();
        link.setId(requireNotNull(record.getLinkId()));
        UserLink userLink = UserLink.builder().user(user).link(link).build();
        userLink.setId(requireNotNull(record.getId()));
        userLink.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        userLink.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return userLink;
    }
}
