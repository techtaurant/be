package com.techtaurant.mainserver.user.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.UserFollows.USER_FOLLOWS;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.Users;
import com.techtaurant.mainserver.jooq.tables.records.UserFollowsRecord;
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserFollow;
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
public class UserFollowRepositoryCustomImpl implements UserFollowRepository {
    private final DSLContext dsl;

    private final Users follower = USERS.as("follower");
    private final Users following = USERS.as("following");

    @Override
    public UserFollow save(UserFollow userFollow) {
        Instant now = Instant.now();
        UUID id = userFollow.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            userFollow.setId(id);
        }
        dsl.insertInto(USER_FOLLOWS)
                .set(USER_FOLLOWS.ID, id)
                .set(
                        USER_FOLLOWS.FOLLOWER_ID,
                        requireNotNull(userFollow.getFollower().getId()))
                .set(
                        USER_FOLLOWS.FOLLOWING_ID,
                        requireNotNull(userFollow.getFollowing().getId()))
                .set(USER_FOLLOWS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .set(USER_FOLLOWS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute();
        userFollow.setCreatedAt(now);
        userFollow.setUpdatedAt(now);
        return userFollow;
    }

    @Override
    public void delete(UserFollow userFollow) {
        UUID id = userFollow.getId();
        if (id != null) {
            dsl.deleteFrom(USER_FOLLOWS).where(USER_FOLLOWS.ID.eq(id)).execute();
        }
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(USER_FOLLOWS).execute();
    }

    @Override
    public int deleteMutualFollows(UUID firstUserId, UUID secondUserId) {
        return dsl.deleteFrom(USER_FOLLOWS)
                .where(USER_FOLLOWS
                        .FOLLOWER_ID
                        .eq(firstUserId)
                        .and(USER_FOLLOWS.FOLLOWING_ID.eq(secondUserId))
                        .or(USER_FOLLOWS.FOLLOWER_ID.eq(secondUserId).and(USER_FOLLOWS.FOLLOWING_ID.eq(firstUserId))))
                .execute();
    }

    @Override
    public UserFollow findByFollowerIdAndFollowingId(UUID followerId, UUID followingId) {
        List<UserFollow> userFollows = fetchUserFollows(
                USER_FOLLOWS.FOLLOWER_ID.eq(followerId).and(USER_FOLLOWS.FOLLOWING_ID.eq(followingId)));
        return userFollows.isEmpty() ? null : userFollows.get(0);
    }

    @Override
    public long countByFollowerId(UUID followerId) {
        return dsl.fetchCount(USER_FOLLOWS, USER_FOLLOWS.FOLLOWER_ID.eq(followerId));
    }

    @Override
    public long countByFollowingId(UUID followingId) {
        return dsl.fetchCount(USER_FOLLOWS, USER_FOLLOWS.FOLLOWING_ID.eq(followingId));
    }

    @Override
    public List<UserFollow> findAllByFollowerIdOrderByCreatedAtDesc(UUID followerId) {
        return fetchUserFollows(USER_FOLLOWS.FOLLOWER_ID.eq(followerId), USER_FOLLOWS.CREATED_AT_UTC.desc());
    }

    @Override
    public List<UserFollow> findAllByFollowingIdOrderByCreatedAtDesc(UUID followingId) {
        return fetchUserFollows(USER_FOLLOWS.FOLLOWING_ID.eq(followingId), USER_FOLLOWS.CREATED_AT_UTC.desc());
    }

    @Override
    public List<UUID> findFollowerIdsByFollowingId(UUID followingId) {
        return dsl
                .select(USER_FOLLOWS.FOLLOWER_ID)
                .from(USER_FOLLOWS)
                .where(USER_FOLLOWS.FOLLOWING_ID.eq(followingId))
                .orderBy(USER_FOLLOWS.CREATED_AT_UTC.desc())
                .fetch(USER_FOLLOWS.FOLLOWER_ID)
                .stream()
                .filter(Objects::nonNull)
                .toList();
    }

    private List<UserFollow> fetchUserFollows(Condition condition, SortField<?>... orderBy) {
        return dsl.select(USER_FOLLOWS.asterisk(), follower.asterisk(), following.asterisk())
                .from(USER_FOLLOWS)
                .join(follower)
                .on(USER_FOLLOWS.FOLLOWER_ID.eq(follower.ID))
                .join(following)
                .on(USER_FOLLOWS.FOLLOWING_ID.eq(following.ID))
                .where(condition)
                .orderBy(Arrays.asList(orderBy))
                .fetch()
                .map(this::toUserFollow);
    }

    private UserFollow toUserFollow(Record record) {
        UserFollowsRecord followRecord = record.into(USER_FOLLOWS);
        UserFollow userFollow = UserFollow.builder()
                .follower(toUser(record.into(follower)))
                .following(toUser(record.into(following)))
                .build();
        userFollow.setId(requireNotNull(followRecord.getId()));
        userFollow.setCreatedAt(requireNotNull(followRecord.getCreatedAtUtc()).toInstant());
        userFollow.setUpdatedAt(requireNotNull(followRecord.getUpdatedAtUtc()).toInstant());
        return userFollow;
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
