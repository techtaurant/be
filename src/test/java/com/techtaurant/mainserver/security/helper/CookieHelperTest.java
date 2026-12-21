package com.techtaurant.mainserver.security.helper;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.security.config.CookieProperties;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtProperties;
import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CookieHelperTest {
    private static final long ACCESS_TOKEN_EXPIRE_MS = 3_600_000L;
    private static final long REFRESH_TOKEN_EXPIRE_MS = 604_800_000L;
    private static final long AUTH_COOKIE_MAX_AGE_SECONDS = 604_800L;
    private static final String REFRESH_TOKEN_PATH = "/open-api/auth";
    private static final String REFRESH_ENDPOINT_PATH = "/open-api/auth/refresh";
    private static final String LOGOUT_ENDPOINT_PATH = "/open-api/auth/logout";
    private static final String DOMAIN_ATTRIBUTE = "Domain=.techtaurant.com;";
    private static final String OAUTH2_AUTHORIZATION_REQUEST_COOKIE = "oauth2_auth_request";
    private static final int OAUTH2_COOKIE_MAX_AGE_SECONDS = 180;

    // Spring이 콜백을 처리하는 경로는 /login/oauth2/code/{registrationId} 하나뿐이고,
    // oauth2_ 쿠키 Path는 그 경로를 담는 상위 경로여야 브라우저가 콜백에만 쿠키를 싣는다.
    // 두 값은 프로덕션 상수를 검증하는 오라클이므로 서로 파생시키지 않고 각각 적는다.
    private static final String OAUTH2_COOKIE_PATH = "/login/oauth2";
    private static final String OAUTH2_CALLBACK_PATH = "/login/oauth2/code/google";
    private static final String API_HOST = "api.techtaurant.com";
    private static final String DEV_API_HOST = "dev-api.techtaurant.com";
    private static final String FRONTEND_HOST = "techtaurant.com";
    private static final String LOCAL_HOST = "localhost";
    private static final URI AUTHORIZATION_URI = URI.create("https://" + API_HOST + "/oauth2/authorization/google");
    private static final URI OAUTH2_CALLBACK_URI = URI.create("https://" + API_HOST + OAUTH2_CALLBACK_PATH);
    private static final URI DEV_OAUTH2_CALLBACK_URI = URI.create("https://" + DEV_API_HOST + OAUTH2_CALLBACK_PATH);
    private static final URI DEV_GENERAL_API_URI = URI.create("https://" + DEV_API_HOST + "/api/users/me");
    private static final URI FRONTEND_SERVER_URI = URI.create("https://" + FRONTEND_HOST + "/");
    private static final URI FRONTEND_REFRESH_URI = URI.create("https://" + FRONTEND_HOST + REFRESH_ENDPOINT_PATH);
    private static final URI GENERAL_API_URI = URI.create("https://" + API_HOST + "/api/users/me");
    private static final URI REFRESH_API_URI = URI.create("https://" + API_HOST + REFRESH_ENDPOINT_PATH);
    private static final URI LOGOUT_API_URI = URI.create("https://" + API_HOST + LOGOUT_ENDPOINT_PATH);
    private static final URI LOCAL_OAUTH2_CALLBACK_URI =
            URI.create("https://" + LOCAL_HOST + ":8080" + OAUTH2_CALLBACK_PATH);
    private static final URI LOCAL_GENERAL_API_URI = URI.create("https://" + LOCAL_HOST + ":8080/api/users/me");

    private CookieHelper cookieHelper;

    @BeforeEach
    void setUp() {
        cookieHelper = new CookieHelper(
                CookieProperties.builder()
                        .secure(true)
                        .httpOnly(true)
                        .sameSite("Lax")
                        .path("/")
                        .build(),
                JwtProperties.builder()
                        .secret("test-secret")
                        .accessTokenExpireMs(ACCESS_TOKEN_EXPIRE_MS)
                        .refreshTokenExpireMs(REFRESH_TOKEN_EXPIRE_MS)
                        .build());
    }

    @Test
    @DisplayName("일반 API에는 accessToken만 전송하고 재발급 API에는 두 인증 쿠키를 전송한다")
    void cookiePathLimitsRefreshTokenRequestHeader() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse legacyResponse = new MockHttpServletResponse();
        addLegacyHostOnlyCookie(legacyResponse, JwtConstants.REFRESH_TOKEN_COOKIE, "legacy-refresh-token", "/");
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, legacyResponse);

        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, response);
        String generalApiCookieHeader = getCookieHeader(cookieManager, GENERAL_API_URI);
        String refreshApiCookieHeader = getCookieHeader(cookieManager, REFRESH_API_URI);

        // then
        assertThat(generalApiCookieHeader).contains("accessToken=access-token").doesNotContain("refreshToken");
        assertThat(refreshApiCookieHeader)
                .contains("accessToken=access-token")
                .contains("refreshToken=refresh-token")
                .doesNotContain("legacy-refresh-token");

        List<String> setCookieHeaders = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(setCookieHeaders).allSatisfy(header -> assertThat(header).contains("SameSite=Lax"));
        assertThat(singleHeader(setCookieHeaders, header -> header.startsWith("accessToken=access-token")))
                .contains("Path=/;");
        assertThat(singleHeader(setCookieHeaders, header -> header.startsWith("refreshToken=refresh-token")))
                .contains("Path=" + REFRESH_TOKEN_PATH + ";");
        assertThat(singleHeader(
                        setCookieHeaders,
                        header -> header.startsWith("refreshToken=")
                                && header.contains("Max-Age=0")
                                && header.contains("Path=/;")))
                .isNotNull();
    }

    @Test
    @DisplayName("인증 쿠키 두 개는 모두 refreshToken 수명만큼 살아남고 OAuth 쿠키만 자체 만료 시각을 갖는다")
    void authCookiesShareRefreshTokenLifetime() {
        // given
        MockHttpServletResponse response = new MockHttpServletResponse();

        // when
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");
        cookieHelper.addCookie(apiHostRequest(), response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE, "oauth-state", 180);

        // then
        List<String> setCookieHeaders = response.getHeaders(HttpHeaders.SET_COOKIE);
        List<String> authCookieHeaders = setCookieHeaders.stream()
                .filter(header -> header.startsWith("accessToken=access-token")
                        || header.startsWith("refreshToken=refresh-token"))
                .toList();
        assertThat(authCookieHeaders).hasSize(2);
        assertThat(authCookieHeaders).allSatisfy(header -> assertThat(header)
                .contains("Max-Age=" + AUTH_COOKIE_MAX_AGE_SECONDS)
                .contains("Expires="));
        assertThat(singleHeader(
                        setCookieHeaders,
                        header -> header.startsWith(OAUTH2_AUTHORIZATION_REQUEST_COOKIE + "=oauth-state")))
                .contains("Max-Age=180")
                .contains("Expires=");
    }

    @Test
    @DisplayName("refreshToken은 재발급과 로그아웃 요청에 함께 실리고 그 밖의 API에는 실리지 않는다")
    void refreshTokenReachesBothAuthEndpoints() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, response);

        // then
        assertThat(getCookieHeader(cookieManager, REFRESH_API_URI)).contains("refreshToken=refresh-token");
        assertThat(getCookieHeader(cookieManager, LOGOUT_API_URI)).contains("refreshToken=refresh-token");
        assertThat(getCookieHeader(cookieManager, GENERAL_API_URI)).doesNotContain("refreshToken");
    }

    @Test
    @DisplayName("재발급 응답은 refreshToken을 동일한 제한 Path에서 갱신한다")
    void refreshResponseUpdatesRefreshTokenAtRestrictedPath() throws IOException {
        // given
        MockHttpServletResponse loginResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(
                apiHostRequest(), loginResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "old-access-token");
        cookieHelper.addAuthCookie(
                apiHostRequest(), loginResponse, JwtConstants.REFRESH_TOKEN_COOKIE, "old-refresh-token");
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, loginResponse);

        MockHttpServletResponse refreshResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(
                apiHostRequest(), refreshResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "new-access-token");
        cookieHelper.addAuthCookie(
                apiHostRequest(), refreshResponse, JwtConstants.REFRESH_TOKEN_COOKIE, "new-refresh-token");

        // when
        storeSetCookies(cookieManager, REFRESH_API_URI, refreshResponse);
        String generalApiCookieHeader = getCookieHeader(cookieManager, GENERAL_API_URI);
        String refreshApiCookieHeader = getCookieHeader(cookieManager, REFRESH_API_URI);

        // then
        assertThat(generalApiCookieHeader)
                .contains("accessToken=new-access-token")
                .doesNotContain("refreshToken");
        assertThat(refreshApiCookieHeader)
                .contains("accessToken=new-access-token")
                .contains("refreshToken=new-refresh-token")
                .doesNotContain("old-refresh-token");
        assertThat(singleHeader(
                        refreshResponse.getHeaders(HttpHeaders.SET_COOKIE),
                        header -> header.startsWith("refreshToken=new-refresh-token")))
                .contains("Path=" + REFRESH_TOKEN_PATH + ";");
    }

    @Test
    @DisplayName("로그아웃 응답은 각 인증 쿠키를 생성할 때와 동일한 Path로 삭제한다")
    void deleteAllAuthCookiesUsesOriginalCookiePaths() throws IOException {
        // given
        MockHttpServletResponse loginResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), loginResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        cookieHelper.addAuthCookie(apiHostRequest(), loginResponse, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, loginResponse);
        MockHttpServletResponse logoutResponse = new MockHttpServletResponse();

        // when
        cookieHelper.deleteAllAuthCookies(logoutResponse);
        storeSetCookies(cookieManager, LOGOUT_API_URI, logoutResponse);

        // then
        List<String> deletionHeaders = logoutResponse.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(deletionHeaders).allSatisfy(header -> assertThat(header).contains("Max-Age=0"));
        assertThat(singleHeader(
                        deletionHeaders,
                        header -> header.startsWith("accessToken=") && header.contains(DOMAIN_ATTRIBUTE)))
                .contains("Path=/;");
        assertThat(singleHeader(
                        deletionHeaders,
                        header -> header.startsWith("refreshToken=")
                                && header.contains("Path=" + REFRESH_TOKEN_PATH + ";")))
                .doesNotContain(DOMAIN_ATTRIBUTE);
        assertThat(getCookieHeader(cookieManager, GENERAL_API_URI)).isEmpty();
        assertThat(getCookieHeader(cookieManager, REFRESH_API_URI)).isEmpty();
    }

    @Test
    @DisplayName("accessToken은 techtaurant.com 하위 도메인인 프론트엔드 서버에서도 읽을 수 있다")
    void accessTokenIsReadableFromFrontendSubdomain() throws IOException {
        // given
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, response);
        String frontendCookieHeader = getCookieHeader(cookieManager, FRONTEND_SERVER_URI);

        // then
        assertThat(singleHeader(
                        response.getHeaders(HttpHeaders.SET_COOKIE),
                        header -> header.startsWith("accessToken=access-token")))
                .contains(DOMAIN_ATTRIBUTE);
        assertThat(frontendCookieHeader).contains("accessToken=access-token");
    }

    @Test
    @DisplayName("refreshToken과 OAuth 쿠키는 API 호스트에만 남아 형제 도메인으로 전송되지 않는다")
    void refreshTokenAndOauthCookiesStayHostOnly() throws IOException {
        // given
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");
        cookieHelper.addCookie(apiHostRequest(), response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE, "oauth-state", 180);
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, response);
        String frontendRefreshCookieHeader = getCookieHeader(cookieManager, FRONTEND_REFRESH_URI);
        String refreshApiCookieHeader = getCookieHeader(cookieManager, REFRESH_API_URI);

        // then
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE))
                .allSatisfy(header -> assertThat(header).doesNotContain("Domain="));
        assertThat(frontendRefreshCookieHeader).isEmpty();
        assertThat(refreshApiCookieHeader).contains("refreshToken=refresh-token");
    }

    @Test
    @DisplayName("techtaurant.com 하위가 아닌 호스트에서는 accessToken에 Domain을 붙이지 않는다")
    void accessTokenOmitsDomainOnNonTechtaurantHost() throws IOException {
        // given
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(localhostRequest(), response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);

        // when
        storeSetCookies(cookieManager, LOCAL_OAUTH2_CALLBACK_URI, response);
        String localApiCookieHeader = getCookieHeader(cookieManager, LOCAL_GENERAL_API_URI);

        // then
        assertThat(singleHeader(
                        response.getHeaders(HttpHeaders.SET_COOKIE),
                        header -> header.startsWith("accessToken=access-token")))
                .doesNotContain("Domain=");
        assertThat(localApiCookieHeader).contains("accessToken=access-token");
    }

    @Test
    @DisplayName("Domain 없이 발급됐던 이전 accessToken은 새 쿠키를 내려줄 때 함께 만료된다")
    void addCookieExpiresLegacyHostOnlyAccessToken() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse legacyResponse = new MockHttpServletResponse();
        addLegacyHostOnlyCookie(legacyResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "legacy-access-token", "/");
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, legacyResponse);

        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(apiHostRequest(), response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, response);

        // then
        assertThat(getCookieHeader(cookieManager, GENERAL_API_URI))
                .contains("accessToken=access-token")
                .doesNotContain("legacy-access-token");
    }

    @Test
    @DisplayName("dev API 로그인이 prod accessToken을 덮어쓴다 - 부모 도메인이 두 환경을 한 슬롯으로 합친 현재 동작")
    void devLoginOverwritesProdAccessTokenSlot() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse prodResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(
                apiHostRequest(), prodResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "prod-access-token");
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, prodResponse);

        MockHttpServletResponse devResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(
                devApiHostRequest(), devResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "dev-access-token");

        // when
        storeSetCookies(cookieManager, DEV_OAUTH2_CALLBACK_URI, devResponse);

        // then
        assertThat(singleHeader(
                        devResponse.getHeaders(HttpHeaders.SET_COOKIE),
                        header -> header.startsWith("accessToken=dev-access-token")))
                .contains(DOMAIN_ATTRIBUTE);
        assertThat(getCookieHeader(cookieManager, GENERAL_API_URI))
                .contains("accessToken=dev-access-token")
                .doesNotContain("prod-access-token");
        assertThat(getCookieHeader(cookieManager, DEV_GENERAL_API_URI)).contains("accessToken=dev-access-token");
    }

    @Test
    @DisplayName("도메인 쿠키와 host-only 쿠키가 함께 남으면 한 요청에 accessToken 두 개가 실려 어느 토큰이 쓰일지 정해지지 않는다")
    void coexistingAccessTokenVariantsMakeRequestHeaderAmbiguous() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse domainResponse = new MockHttpServletResponse();
        cookieHelper.addAuthCookie(
                apiHostRequest(), domainResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "domain-access-token");
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, domainResponse);

        MockHttpServletResponse rolledBackResponse = new MockHttpServletResponse();
        addLegacyHostOnlyCookie(rolledBackResponse, JwtConstants.ACCESS_TOKEN_COOKIE, "host-only-access-token", "/");

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, rolledBackResponse);
        String cookieHeader = getCookieHeader(cookieManager, GENERAL_API_URI);

        // then
        assertThat(cookieHeader)
                .contains("accessToken=domain-access-token")
                .contains("accessToken=host-only-access-token");
        assertThat(Arrays.stream(cookieHeader.split("; ", -1))
                        .filter(cookie -> cookie.startsWith("accessToken="))
                        .count())
                .isEqualTo(2L);
    }

    @Test
    @DisplayName("OAuth 쿠키는 콜백 요청에만 실리고 로그인 진행 중인 일반 API 요청에는 실리지 않는다")
    void oauthCookiesReachCallbackOnly() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse response = new MockHttpServletResponse();
        cookieHelper.addCookie(
                apiHostRequest(),
                response,
                OAUTH2_AUTHORIZATION_REQUEST_COOKIE,
                "oauth-state",
                OAUTH2_COOKIE_MAX_AGE_SECONDS);

        // when
        storeSetCookies(cookieManager, AUTHORIZATION_URI, response);

        // then
        // 오라클로 쓰는 java.net.CookieManager의 path 매칭은 HttpCookie.pathMatches = 단순 startsWith라
        // RFC 6265 §5.1.4가 요구하는 경계(`/`)를 보지 않는다. 경로 경계는 발급 헤더의 Path를 직접 단언해야 지켜진다.
        assertThat(singleHeader(response.getHeaders(HttpHeaders.SET_COOKIE)))
                .startsWith(OAUTH2_AUTHORIZATION_REQUEST_COOKIE + "=oauth-state")
                .contains("Path=" + OAUTH2_COOKIE_PATH + ";");
        assertThat(getCookieHeader(cookieManager, OAUTH2_CALLBACK_URI))
                .contains(OAUTH2_AUTHORIZATION_REQUEST_COOKIE + "=oauth-state");
        assertThat(getCookieHeader(cookieManager, GENERAL_API_URI)).doesNotContain(OAUTH2_AUTHORIZATION_REQUEST_COOKIE);
    }

    @Test
    @DisplayName("OAuth 쿠키 삭제는 발급과 같은 Path를 써서 브라우저에서 실제로 제거된다")
    void oauthCookieDeletionMatchesIssuedPath() throws IOException {
        // given
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        MockHttpServletResponse issueResponse = new MockHttpServletResponse();
        cookieHelper.addCookie(
                apiHostRequest(),
                issueResponse,
                OAUTH2_AUTHORIZATION_REQUEST_COOKIE,
                "oauth-state",
                OAUTH2_COOKIE_MAX_AGE_SECONDS);
        storeSetCookies(cookieManager, AUTHORIZATION_URI, issueResponse);

        MockHttpServletResponse deleteResponse = new MockHttpServletResponse();
        cookieHelper.deleteCookie(deleteResponse, OAUTH2_AUTHORIZATION_REQUEST_COOKIE);

        // when
        storeSetCookies(cookieManager, OAUTH2_CALLBACK_URI, deleteResponse);

        // then
        assertThat(getCookieHeader(cookieManager, OAUTH2_CALLBACK_URI))
                .doesNotContain(OAUTH2_AUTHORIZATION_REQUEST_COOKIE);
    }

    private MockHttpServletRequest apiHostRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName(API_HOST);
        return request;
    }

    private MockHttpServletRequest devApiHostRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName(DEV_API_HOST);
        return request;
    }

    private MockHttpServletRequest localhostRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName(LOCAL_HOST);
        return request;
    }

    private void addLegacyHostOnlyCookie(MockHttpServletResponse response, String name, String value, String path) {
        ResponseCookie legacyCookie = ResponseCookie.from(name, value)
                .maxAge(Duration.ofDays(7))
                .path(path)
                .httpOnly(true)
                .secure(true)
                .sameSite("Lax")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, legacyCookie.toString());
    }

    private void storeSetCookies(CookieManager cookieManager, URI responseUri, MockHttpServletResponse response)
            throws IOException {
        for (String setCookieHeader : response.getHeaders(HttpHeaders.SET_COOKIE)) {
            cookieManager.put(responseUri, Map.of(HttpHeaders.SET_COOKIE, List.of(setCookieHeader)));
        }
    }

    private String getCookieHeader(CookieManager cookieManager, URI requestUri) throws IOException {
        List<String> cookies =
                cookieManager.get(requestUri, Collections.emptyMap()).get(HttpHeaders.COOKIE);
        if (cookies == null) {
            return "";
        }
        return String.join("; ", cookies);
    }

    // Kotlin의 single { }과 같은 조건으로 실패한다. 조건에 맞는 헤더가 없거나 둘 이상이면 예외를 던져 테스트가 실패한다.
    private static String singleHeader(List<String> headers, Predicate<String> condition) {
        List<String> matchedHeaders = headers.stream().filter(condition).toList();
        if (matchedHeaders.isEmpty()) {
            throw new NoSuchElementException("Collection contains no element matching the predicate.");
        }
        if (matchedHeaders.size() > 1) {
            throw new IllegalArgumentException("Collection contains more than one matching element.");
        }
        return matchedHeaders.get(0);
    }

    // Kotlin의 single()과 같은 조건으로 실패한다. 헤더가 없거나 둘 이상이면 예외를 던져 테스트가 실패한다.
    private static String singleHeader(List<String> headers) {
        if (headers.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (headers.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return headers.get(0);
    }
}
