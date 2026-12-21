package com.techtaurant.mainserver.security.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@DisplayName("JooqRefreshTokenStore 통합 테스트")
class JooqRefreshTokenStoreIntegrationTest extends IntegrationTest {
    private static final String REFRESH_TOKEN = "stored-refresh-token";
    private static final String OTHER_DEVICE_REFRESH_TOKEN = "other-device-refresh-token";

    @Autowired
    private RefreshTokenStore refreshTokenStore;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("저장한 refresh token은 같은 값으로 대조할 때만 확인된다")
    void storedRefreshTokenMatchesOnlyTheSameValue() {
        // Given
        UUID userId = createUser();

        // When
        refreshTokenStore.save(userId, REFRESH_TOKEN);

        // Then
        assertThat(refreshTokenStore.exists(userId, REFRESH_TOKEN)).isTrue();
        assertThat(refreshTokenStore.exists(userId, "another-refresh-token")).isFalse();
    }

    @Test
    @DisplayName("원문이 아니라 해시로 보관해 저장소가 유출돼도 토큰을 그대로 쓸 수 없다")
    void refreshTokenIsStoredAsHash() {
        // Given
        UUID userId = createUser();

        // When
        refreshTokenStore.save(userId, REFRESH_TOKEN);

        // Then
        String storedTokenHash = jdbcTemplate.queryForObject(
                "SELECT token_hash FROM user_refresh_tokens WHERE user_id = ?", String.class, userId);
        assertThat(storedTokenHash).isNotEqualTo(REFRESH_TOKEN);
    }

    @Test
    @DisplayName("한 사용자가 여러 기기에서 로그인하면 각 기기의 토큰이 함께 유효하다")
    void refreshTokensFromMultipleDevicesCoexist() {
        // Given
        UUID userId = createUser();

        // When
        refreshTokenStore.save(userId, REFRESH_TOKEN);
        refreshTokenStore.save(userId, OTHER_DEVICE_REFRESH_TOKEN);

        // Then
        assertThat(refreshTokenStore.exists(userId, REFRESH_TOKEN)).isTrue();
        assertThat(refreshTokenStore.exists(userId, OTHER_DEVICE_REFRESH_TOKEN)).isTrue();
    }

    @Test
    @DisplayName("새 토큰을 저장할 때 같은 사용자의 만료된 토큰을 함께 걷어낸다")
    void savingRefreshTokenRemovesExpiredRowsOfTheSameUser() {
        // Given
        UUID userId = createUser();
        refreshTokenStore.save(userId, REFRESH_TOKEN);
        expire(userId, REFRESH_TOKEN);

        // When
        refreshTokenStore.save(userId, OTHER_DEVICE_REFRESH_TOKEN);

        // Then
        assertThat(countRefreshTokensOf(userId)).isEqualTo(1);
        assertThat(refreshTokenStore.exists(userId, OTHER_DEVICE_REFRESH_TOKEN)).isTrue();
    }

    @Test
    @DisplayName("만료 시각이 지난 refresh token은 값이 같아도 확인되지 않는다")
    void expiredRefreshTokenIsNotMatched() {
        // Given
        UUID userId = createUser();
        refreshTokenStore.save(userId, REFRESH_TOKEN);

        // When
        expire(userId, REFRESH_TOKEN);

        // Then
        assertThat(refreshTokenStore.exists(userId, REFRESH_TOKEN)).isFalse();
    }

    @Test
    @DisplayName("한 기기를 로그아웃해도 다른 기기의 토큰은 남는다")
    void deletingOneRefreshTokenKeepsTheOthers() {
        // Given
        UUID userId = createUser();
        refreshTokenStore.save(userId, REFRESH_TOKEN);
        refreshTokenStore.save(userId, OTHER_DEVICE_REFRESH_TOKEN);

        // When
        refreshTokenStore.delete(userId, REFRESH_TOKEN);

        // Then
        assertThat(refreshTokenStore.exists(userId, REFRESH_TOKEN)).isFalse();
        assertThat(refreshTokenStore.exists(userId, OTHER_DEVICE_REFRESH_TOKEN)).isTrue();
    }

    private void expire(UUID userId, String refreshToken) {
        jdbcTemplate.update(
                "UPDATE user_refresh_tokens SET expires_at = now() - interval '1 second' WHERE user_id = ? AND token_hash = ?",
                userId,
                jwtTokenProvider.hashToken(refreshToken));
    }

    private int countRefreshTokensOf(UUID userId) {
        Integer refreshTokenCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM user_refresh_tokens WHERE user_id = ?", Integer.class, userId);
        return refreshTokenCount != null ? refreshTokenCount : 0;
    }

    private UUID createUser() {
        User user = userRepository.save(User.builder()
                .name("재발급 사용자 " + UUID.randomUUID())
                .email("refresh-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("refresh-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("")
                .build());

        return requireNotNull(user.getId());
    }
}
