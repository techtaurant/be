package com.techtaurant.mainserver.user.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.UserTokens.USER_TOKENS;
import static com.techtaurant.mainserver.jooq.tables.Users.USERS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserToken;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class UserTokenRepositoryCustomImpl implements UserTokenRepository {
    private final DSLContext dsl;

    @Override
    public UserToken saveAndFlush(UserToken userToken) {
        Instant now = Instant.now();
        UUID id = userToken.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            userToken.setId(id);
        }
        dsl.insertInto(USER_TOKENS)
                .set(USER_TOKENS.ID, id)
                .set(USER_TOKENS.USER_ID, requireNotNull(userToken.getUser().getId()))
                .set(USER_TOKENS.NAME, userToken.getName())
                .set(USER_TOKENS.TOKEN_HASH, userToken.getTokenHash())
                .set(USER_TOKENS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .set(USER_TOKENS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .execute();
        userToken.setCreatedAt(now);
        userToken.setUpdatedAt(now);
        return userToken;
    }

    @Override
    public long deleteAllByUserId(UUID userId) {
        return dsl.deleteFrom(USER_TOKENS).where(USER_TOKENS.USER_ID.eq(userId)).execute();
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(USER_TOKENS).execute();
    }

    @Override
    public List<UserToken> findAll() {
        return dsl.selectFrom(USER_TOKENS).fetch().map(record -> {
            User user = User.builder()
                    .name("")
                    .email("")
                    .provider(OAuthProvider.GOOGLE)
                    .identifier("")
                    .role(UserRole.USER)
                    .profileImageUrl("")
                    .build();
            user.setId(requireNotNull(record.getUserId()));
            UserToken userToken = UserToken.builder()
                    .user(user)
                    .name(requireNotNull(record.getName()))
                    .tokenHash(requireNotNull(record.getTokenHash()))
                    .build();
            userToken.setId(requireNotNull(record.getId()));
            userToken.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
            userToken.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
            return userToken;
        });
    }

    @Override
    public long count() {
        return dsl.fetchCount(USER_TOKENS);
    }

    @Override
    public boolean existsByUserIdAndTokenHashAndUserRole(UUID userId, String tokenHash, UserRole role) {
        return dsl.fetchExists(dsl.selectOne()
                .from(USER_TOKENS)
                .join(USERS)
                .on(USER_TOKENS.USER_ID.eq(USERS.ID))
                .where(USER_TOKENS
                        .USER_ID
                        .eq(userId)
                        .and(USER_TOKENS.TOKEN_HASH.eq(tokenHash))
                        .and(USERS.ROLE.eq(postgresEnumValue("user_role", role)))));
    }
}
