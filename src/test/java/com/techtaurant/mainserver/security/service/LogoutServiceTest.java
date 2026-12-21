package com.techtaurant.mainserver.security.service;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LogoutServiceTest {
    private static final String REFRESH_TOKEN = "device-refresh-token";
    private static final String STALE_REFRESH_TOKEN = "stale-device-refresh-token";

    private final CookieHelper cookieHelper = mock(CookieHelper.class);
    private final JwtTokenProvider jwtTokenProvider = strictMock(JwtTokenProvider.class);
    private final RefreshTokenStore refreshTokenStore = mock(RefreshTokenStore.class);
    private LogoutService logoutService;

    @BeforeEach
    void setUp() {
        logoutService = new LogoutService(cookieHelper, jwtTokenProvider, refreshTokenStore);
    }

    @Test
    @DisplayName("요청에 실려 온 refreshToken의 세션만 폐기하고 인증 쿠키를 삭제한다")
    void logoutCurrentDeviceRevokesOnlyTheRequestingSession() {
        // given
        UUID userId = UUID.randomUUID();
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        doReturn(List.of(REFRESH_TOKEN)).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(REFRESH_TOKEN);

        // when
        logoutService.logoutCurrentDevice(request, response);

        // then
        verify(refreshTokenStore, times(1)).delete(userId, REFRESH_TOKEN);
        verify(cookieHelper, times(1)).deleteAllAuthCookies(response);
    }

    @Test
    @DisplayName("이름이 같은 refreshToken 쿠키가 여러 개 오면 후보를 모두 폐기한다")
    void logoutCurrentDeviceRevokesEveryDuplicateCookie() {
        // given
        UUID userId = UUID.randomUUID();
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        doReturn(List.of(REFRESH_TOKEN, STALE_REFRESH_TOKEN))
                .when(cookieHelper)
                .getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(REFRESH_TOKEN);
        doReturn(userId).when(jwtTokenProvider).validateAndGetRefreshTokenUserId(STALE_REFRESH_TOKEN);

        // when
        logoutService.logoutCurrentDevice(request, response);

        // then
        verify(refreshTokenStore, times(1)).delete(userId, REFRESH_TOKEN);
        verify(refreshTokenStore, times(1)).delete(userId, STALE_REFRESH_TOKEN);
    }

    @Test
    @DisplayName("서버가 발급하지 않은 쿠키 값은 건너뛰고 쿠키 정리는 그대로 수행한다")
    void logoutCurrentDeviceSkipsUnparseableCookieValue() {
        // given
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        doReturn(List.of("not-a-jwt")).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        doThrow(new MalformedJwtException("malformed"))
                .when(jwtTokenProvider)
                .validateAndGetRefreshTokenUserId("not-a-jwt");

        // when
        logoutService.logoutCurrentDevice(request, response);

        // then
        verify(refreshTokenStore, never()).delete(any(), any());
        verify(cookieHelper, times(1)).deleteAllAuthCookies(response);
    }

    @Test
    @DisplayName("refreshToken 쿠키가 없으면 폐기할 세션이 없으므로 쿠키 정리만 수행한다")
    void logoutCurrentDeviceWithoutRefreshTokenCookieOnlyClearsCookies() {
        // given
        HttpServletRequest request = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        doReturn(Collections.emptyList()).when(cookieHelper).getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);

        // when
        logoutService.logoutCurrentDevice(request, response);

        // then
        verify(refreshTokenStore, never()).delete(any(), any());
        verify(cookieHelper, times(1)).deleteAllAuthCookies(response);
    }

    @Test
    @DisplayName("옛 경로는 폐기할 세션을 특정할 수 없으므로 인증 쿠키만 삭제하고 서버 세션은 남긴다")
    void clearAuthCookiesLeavesEverySessionOfTheUser() {
        // given
        HttpServletResponse response = mock(HttpServletResponse.class);

        // when
        logoutService.clearAuthCookies(response);

        // then
        verify(refreshTokenStore, never()).delete(any(), any());
        verify(cookieHelper, times(1)).deleteAllAuthCookies(response);
    }
}
