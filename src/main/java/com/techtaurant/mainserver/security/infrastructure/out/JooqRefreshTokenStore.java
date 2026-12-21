package com.techtaurant.mainserver.security.infrastructure.out;

import static com.techtaurant.mainserver.jooq.tables.UserRefreshTokens.USER_REFRESH_TOKENS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.security.jwt.JwtProperties;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JooqRefreshTokenStore implements RefreshTokenStore {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final DSLContext dsl;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;

    /**
     * 사용자당 행 수를 제한하지 않으므로, 새 세션을 추가할 때 같은 사용자의 만료된 세션을 함께 걷어낸다.
     */
    @Override
    public void save(UUID userId, String refreshToken) {
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);

        deleteExpired(userId, now);

        dsl.insertInto(USER_REFRESH_TOKENS)
                .set(USER_REFRESH_TOKENS.ID, UuidCreator.getTimeOrderedEpoch())
                .set(USER_REFRESH_TOKENS.USER_ID, userId)
                .set(USER_REFRESH_TOKENS.TOKEN_HASH, jwtTokenProvider.hashToken(refreshToken))
                .set(
                        USER_REFRESH_TOKENS.EXPIRES_AT,
                        now.plusNanos(jwtProperties.getRefreshTokenExpireMs() * NANOS_PER_MILLI))
                .set(USER_REFRESH_TOKENS.CREATED_AT_UTC, now)
                .set(USER_REFRESH_TOKENS.UPDATED_AT_UTC, now)
                .execute();
    }

    @Override
    public boolean exists(UUID userId, String refreshToken) {
        return dsl.fetchExists(dsl.selectOne()
                .from(USER_REFRESH_TOKENS)
                .where(USER_REFRESH_TOKENS
                        .USER_ID
                        .eq(userId)
                        .and(USER_REFRESH_TOKENS.TOKEN_HASH.eq(jwtTokenProvider.hashToken(refreshToken)))
                        .and(USER_REFRESH_TOKENS.EXPIRES_AT.gt(Instant.now().atOffset(ZoneOffset.UTC)))));
    }

    @Override
    public void delete(UUID userId, String refreshToken) {
        dsl.deleteFrom(USER_REFRESH_TOKENS)
                .where(USER_REFRESH_TOKENS
                        .USER_ID
                        .eq(userId)
                        .and(USER_REFRESH_TOKENS.TOKEN_HASH.eq(jwtTokenProvider.hashToken(refreshToken))))
                .execute();
    }

    private void deleteExpired(UUID userId, OffsetDateTime now) {
        dsl.deleteFrom(USER_REFRESH_TOKENS)
                .where(USER_REFRESH_TOKENS.USER_ID.eq(userId).and(USER_REFRESH_TOKENS.EXPIRES_AT.le(now)))
                .execute();
    }
}
