package com.techtaurant.mainserver.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.user.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JwtTokenProvider UTC Instant 테스트")
class JwtTokenProviderTest {
    private final JwtProperties properties = JwtProperties.builder()
            .secret("test-jwt-secret-key-minimum-256-bits-for-hs256-algorithm")
            .accessTokenExpireMs(3_600_000L)
            .refreshTokenExpireMs(604_800_000L)
            .build();
    private final JwtTokenProvider provider = new JwtTokenProvider(properties);
    private final SecretKey secretKey =
            Keys.hmacShaKeyFor(properties.getSecret().getBytes(StandardCharsets.UTF_8));

    @Test
    @DisplayName("Access token은 UTC epoch 기반 iat/exp를 발급하고 claims를 검증할 수 있다")
    void createAccessToken_usesAbsoluteIssuedAtAndExpiration() {
        UUID userId = UUID.randomUUID();
        long beforeIssue = System.currentTimeMillis();

        String token = provider.createAccessToken(userId, UserRole.ADMIN);
        long afterIssue = System.currentTimeMillis();

        Claims parsedClaims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        JwtClaims validatedClaims = provider.validateAndGetClaims(token);

        assertThat(validatedClaims.getUserId()).isEqualTo(userId);
        assertThat(validatedClaims.getRole()).isEqualTo(UserRole.ADMIN.getKey());
        assertThat(validatedClaims.getIsPermanent()).isFalse();
        assertThat(parsedClaims.getIssuedAt()).isBetween(new Date(beforeIssue - 1_000L), new Date(afterIssue + 1_000L));
        assertThat(parsedClaims.getExpiration().getTime()
                        - parsedClaims.getIssuedAt().getTime())
                .isEqualTo(properties.getAccessTokenExpireMs());
    }

    @Test
    @DisplayName("Refresh token은 refresh 전용 검증으로 userId를 돌려준다")
    void validateAndGetRefreshTokenUserId_acceptsRefreshToken() {
        UUID userId = UUID.randomUUID();

        String token = provider.createRefreshToken(userId);

        assertThat(provider.validateAndGetRefreshTokenUserId(token)).isEqualTo(userId);
    }

    @Test
    @DisplayName("Permanent access token은 만료 시간이 없고 permanent claim을 포함한다")
    void createPermanentAccessToken_hasNoExpirationAndContainsPermanentClaim() {
        UUID userId = UUID.randomUUID();

        String token = provider.createPermanentAccessToken(userId, UserRole.COMPANY);

        Claims parsedClaims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        JwtClaims validatedClaims = provider.validateAndGetClaims(token);

        assertThat(validatedClaims.getUserId()).isEqualTo(userId);
        assertThat(validatedClaims.getRole()).isEqualTo(UserRole.COMPANY.getKey());
        assertThat(validatedClaims.getIsPermanent()).isTrue();
        assertThat(parsedClaims.getExpiration()).isNull();
    }
}
