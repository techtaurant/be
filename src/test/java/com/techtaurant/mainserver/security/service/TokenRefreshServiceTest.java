package com.techtaurant.mainserver.security.service;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TokenRefreshServiceTest {
    private TokenRefreshService tokenRefreshService;
    private final CookieHelper cookieHelper = strictMock(CookieHelper.class);
    private final JwtTokenProvider jwtTokenProvider = strictMock(JwtTokenProvider.class);
    private final RefreshTokenStore refreshTokenStore = strictMock(RefreshTokenStore.class);
    private final UserRepository userRepository = strictMock(UserRepository.class);

    @BeforeEach
    void setUp() {
        tokenRefreshService =
                new TokenRefreshService(cookieHelper, jwtTokenProvider, refreshTokenStore, userRepository);
    }

    @Test
    @DisplayName("토큰 리프레시 성공")
    void token_refresh_success() {
        // given
        UUID userId = UUID.randomUUID();
        String refreshTokenValue = "valid-refresh-token";
        String newAccessToken = "new-access-token";
        String newRefreshToken = "new-refresh-token";
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        User user = strictMock(User.class);
        doReturn(UserRole.USER).when(user).getRole();

        doReturn(List.of(refreshTokenValue)).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doNothing().when(cookieHelper).addAuthCookie(any(), any(), any(), any());
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(refreshTokenValue);
        doReturn(true).when(refreshTokenStore).exists(userId, refreshTokenValue);
        doReturn(Optional.of(user)).when(userRepository).findById(userId);
        doReturn(newAccessToken).when(jwtTokenProvider).createAccessToken(userId, UserRole.USER);
        doReturn(newRefreshToken).when(jwtTokenProvider).createRefreshToken(userId);
        doNothing().when(refreshTokenStore).delete(userId, refreshTokenValue);
        doNothing().when(refreshTokenStore).save(userId, newRefreshToken);

        // when
        tokenRefreshService.execute(request, response);

        // then
        verify(cookieHelper, atLeastOnce())
                .addAuthCookie(request, response, JwtConstants.ACCESS_TOKEN_COOKIE, newAccessToken);
        verify(cookieHelper, atLeastOnce())
                .addAuthCookie(request, response, JwtConstants.REFRESH_TOKEN_COOKIE, newRefreshToken);
        verify(refreshTokenStore, atLeastOnce()).delete(userId, refreshTokenValue);
        verify(refreshTokenStore, atLeastOnce()).save(userId, newRefreshToken);
    }

    @Test
    @DisplayName("저장소에 없거나 일치하지 않는 리프레시 토큰으로 요청 시 예외 발생 (토큰 재사용 공격 방어)")
    void refresh_with_token_missing_from_store() {
        // given
        UUID userId = UUID.randomUUID();
        String refreshTokenValue = "non-existent-token";
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = strictMock(HttpServletResponse.class);

        doReturn(List.of(refreshTokenValue)).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(refreshTokenValue);
        doReturn(false).when(refreshTokenStore).exists(userId, refreshTokenValue);

        // when & then
        ApiException exception = assertThrows(ApiException.class, () -> tokenRefreshService.execute(request, response));
        assertEquals(JwtStatus.INVALID_REFRESH_TOKEN, exception.getStatus());
    }

    @Test
    @DisplayName("만료된 리프레시 토큰으로 요청 시 예외 발생")
    void refresh_with_expired_token() {
        // given
        String refreshTokenValue = "expired-refresh-token";
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = strictMock(HttpServletResponse.class);

        doReturn(List.of(refreshTokenValue)).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doThrow(new ExpiredJwtException(null, null, "expired"))
                .when(jwtTokenProvider)
                .validateAndGetRefreshTokenUserId(refreshTokenValue);

        // when & then
        ApiException exception = assertThrows(ApiException.class, () -> tokenRefreshService.execute(request, response));
        assertEquals(JwtStatus.REFRESH_TOKEN_EXPIRED, exception.getStatus());
    }

    @Test
    @DisplayName("이름이 같은 refreshToken 쿠키가 여러 개 오면 저장소가 인정하는 토큰으로 재발급한다")
    void refresh_iterates_duplicate_refresh_token_cookies() {
        // given
        UUID userId = UUID.randomUUID();
        String staleRefreshToken = "stale-refresh-token";
        String liveRefreshToken = "live-refresh-token";
        String newAccessToken = "new-access-token";
        String newRefreshToken = "new-refresh-token";
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        User user = strictMock(User.class);
        doReturn(UserRole.USER).when(user).getRole();

        doReturn(List.of(staleRefreshToken, liveRefreshToken))
                .when(cookieHelper)
                .getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doNothing().when(cookieHelper).addAuthCookie(any(), any(), any(), any());
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(staleRefreshToken);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(liveRefreshToken);
        doReturn(false).when(refreshTokenStore).exists(userId, staleRefreshToken);
        doReturn(true).when(refreshTokenStore).exists(userId, liveRefreshToken);
        doReturn(Optional.of(user)).when(userRepository).findById(userId);
        doReturn(newAccessToken).when(jwtTokenProvider).createAccessToken(userId, UserRole.USER);
        doReturn(newRefreshToken).when(jwtTokenProvider).createRefreshToken(userId);
        doNothing().when(refreshTokenStore).delete(userId, liveRefreshToken);
        doNothing().when(refreshTokenStore).save(userId, newRefreshToken);

        // when
        tokenRefreshService.execute(request, response);

        // then
        verify(refreshTokenStore, times(1)).delete(userId, liveRefreshToken);
        verify(refreshTokenStore, never()).delete(userId, staleRefreshToken);
    }

    @Test
    @DisplayName("refreshToken 쿠키가 하나도 없으면 누락으로 알린다")
    void refresh_without_any_refresh_token_cookie() {
        // given
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = strictMock(HttpServletResponse.class);

        doReturn(Collections.emptyList()).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);

        // when & then
        ApiException exception = assertThrows(ApiException.class, () -> tokenRefreshService.execute(request, response));
        assertEquals(JwtStatus.MISSING_REFRESH_TOKEN, exception.getStatus());
    }

    @Test
    @DisplayName("User가 존재하지 않을 경우 예외 발생")
    void refresh_with_non_existent_user() {
        // given
        UUID userId = UUID.randomUUID();
        String refreshTokenValue = "valid-refresh-token";
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = strictMock(HttpServletResponse.class);

        doReturn(List.of(refreshTokenValue)).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(refreshTokenValue);
        doReturn(true).when(refreshTokenStore).exists(userId, refreshTokenValue);
        doReturn(Optional.empty()).when(userRepository).findById(userId);

        // when & then
        ApiException exception = assertThrows(ApiException.class, () -> tokenRefreshService.execute(request, response));
        assertEquals(JwtStatus.INVALID_REFRESH_TOKEN, exception.getStatus());
    }
}
