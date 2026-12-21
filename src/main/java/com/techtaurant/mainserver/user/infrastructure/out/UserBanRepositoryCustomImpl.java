package com.techtaurant.mainserver.user.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.UserBans.USER_BANS;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.Users;
import com.techtaurant.mainserver.jooq.tables.records.UserBansRecord;
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SortField;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class UserBanRepositoryCustomImpl implements UserBanRepository {
    private final DSLContext dsl;

    private final Users bannedUser = USERS.as("banned_user");

    @Override
    public UserBan save(UserBan userBan) {
        Instant now = Instant.now();
        UUID id = userBan.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            userBan.setId(id);
        }
        dsl.insertInto(USER_BANS)
                .set(USER_BANS.ID, id)
                .set(USER_BANS.USER_ID, requireNotNull(userBan.getUser().getId()))
                .set(
                        USER_BANS.BANNED_USER_ID,
                        requireNotNull(userBan.getBannedUser().getId()))
                .set(USER_BANS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .set(USER_BANS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute();
        userBan.setCreatedAt(now);
        userBan.setUpdatedAt(now);
        return userBan;
    }

    @Override
    public void delete(UserBan userBan) {
        UUID id = userBan.getId();
        if (id != null) {
            dsl.deleteFrom(USER_BANS).where(USER_BANS.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(USER_BANS).execute();
    }

    @Override
    public UserBan findByUserIdAndBannedUserId(UUID userId, UUID bannedUserId) {
        List<UserBan> userBans =
                fetchUserBans(USER_BANS.USER_ID.eq(userId).and(USER_BANS.BANNED_USER_ID.eq(bannedUserId)));
        return userBans.isEmpty() ? null : userBans.get(0);
    }

    @Override
    public List<UserBan> findAllByUserIdOrderByCreatedAtDesc(UUID userId) {
        return fetchUserBans(USER_BANS.USER_ID.eq(userId), USER_BANS.CREATED_AT_UTC.desc());
    }

    @Override
    public List<UUID> findBannedUserIdsByUserId(UUID userId) {
        return dsl
                .select(USER_BANS.BANNED_USER_ID)
                .from(USER_BANS)
                .where(USER_BANS.USER_ID.eq(userId))
                .fetch(USER_BANS.BANNED_USER_ID)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    private List<UserBan> fetchUserBans(Condition condition, SortField<?>... orderBy) {
        return dsl.select(USER_BANS.asterisk(), bannedUser.asterisk())
                .from(USER_BANS)
                .join(bannedUser)
                .on(USER_BANS.BANNED_USER_ID.eq(bannedUser.ID))
                .where(condition)
                .orderBy(Arrays.asList(orderBy))
                .fetch()
                .map(this::toUserBan);
    }

    private UserBan toUserBan(Record record) {
        UserBansRecord userBanRecord = record.into(USER_BANS);
        User banned = toUser(record.into(bannedUser));
        User owner = userReference(requireNotNull(userBanRecord.getUserId()));

        UserBan userBan = UserBan.builder().user(owner).bannedUser(banned).build();
        userBan.setId(requireNotNull(userBanRecord.getId()));
        userBan.setCreatedAt(requireNotNull(userBanRecord.getCreatedAtUtc()).toInstant());
        userBan.setUpdatedAt(requireNotNull(userBanRecord.getUpdatedAtUtc()).toInstant());
        return userBan;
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

    private User toUser(UsersRecord usersRecord) {
        String profileImageUrl = usersRecord.getProfileImageUrl();
        User user = User.builder()
                .name(requireNotNull(usersRecord.getName()))
                .email(requireNotNull(usersRecord.getEmail()))
                .provider(OAuthProvider.valueOf(requireNotNull(usersRecord.getProvider())))
                .identifier(requireNotNull(usersRecord.getIdentifier()))
                .role(UserRole.valueOf(requireNotNull(usersRecord.getRole())))
                .profileImageUrl(profileImageUrl == null ? "" : profileImageUrl)
                .serviceProfileImageAttachmentId(usersRecord.getServiceProfileImageAttachmentId())
                .build();
        user.setId(requireNotNull(usersRecord.getId()));
        user.setCreatedAt(requireNotNull(usersRecord.getCreatedAtUtc()).toInstant());
        user.setUpdatedAt(requireNotNull(usersRecord.getUpdatedAtUtc()).toInstant());
        return user;
    }
}
