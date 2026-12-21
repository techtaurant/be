package com.techtaurant.mainserver.security.jwt;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtaurant.mainserver.common.status.StatusMessageResolver;
import com.techtaurant.mainserver.config.MessageSourceConfig;
import com.techtaurant.mainserver.security.config.CookieProperties;
import com.techtaurant.mainserver.security.handler.CustomAuthenticationEntryPoint;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthenticationFilterTest {
    private static final String OPTIONAL_AUTH_PATH = "/open-api/posts";
    private static final String REFRESH_PATH = "/open-api/auth/refresh";
    private static final String DEV_LOGIN_PATH = "/open-api/dev/auth/login";
    private static final String PROTECTED_PATH = "/api/users/me";
    private static final String EXPIRED_TOKEN = "expired-access-token";
    private static final String MALFORMED_TOKEN = "malformed-access-token";
    private static final String VALID_TOKEN = "valid-access-token";
    private static final String LEGACY_TOKEN = "legacy-access-token";
    private static final String TEST_SECRET = "test-secret-key-for-jwt-properties-in-filter-unit-test";
    private static final String ACCESS_TOKEN_COOKIE_DOMAIN = ".techtaurant.com";
    private static final UUID AUTHENTICATED_USER_ID = UUID.randomUUID();

    private final JwtTokenProvider jwtTokenProvider = strictMock(JwtTokenProvider.class);
    private final UserTokenRepository userTokenRepository = strictMock(UserTokenRepository.class);
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @BeforeEach
    void setUp() {
        jwtAuthenticationFilter = new JwtAuthenticationFilter(
                jwtTokenProvider,
                userTokenRepository,
                new CustomAuthenticationEntryPoint(
                        new ObjectMapper(), new StatusMessageResolver(new MessageSourceConfig().messageSource())),
                new CookieHelper(
                        CookieProperties.builder().build(),
                        JwtProperties.builder().secret(TEST_SECRET).build()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("인증 없이도 응답하는 경로에서 accessToken이 만료되면 재발급을 요청할 수 있도록 401로 알려준다")
    void expiredTokenOnOptionalAuthPathIsReportedAsUnauthorized() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(OPTIONAL_AUTH_PATH, EXPIRED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
        assertThat(customStatusCodeOf(response)).isEqualTo(JwtStatus.ACCESS_TOKEN_EXPIRED.getCustomStatusCode());
        assertThat(filterChain.getRequest()).isNull();
    }

    @Test
    @DisplayName("인증 없이도 응답하는 경로에 토큰이 없으면 비로그인 사용자로 요청을 그대로 통과시킨다")
    void missingTokenOnOptionalAuthPathPassesThroughAsAnonymous() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest("GET", OPTIONAL_AUTH_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("재발급 경로는 만료된 accessToken을 들고 오는 것이 정상이므로 401로 막지 않는다")
    void expiredTokenOnRefreshPathIsNotBlocked() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(REFRESH_PATH, EXPIRED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    @DisplayName("개발용 로그인 경로도 만료된 accessToken을 들고 온 재로그인을 막지 않는다")
    void expiredTokenOnDevLoginPathIsNotBlocked() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(DEV_LOGIN_PATH, EXPIRED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    @DisplayName("재발급으로 되살릴 수 없는 손상된 토큰은 비로그인 사용자로 통과시켜 콘텐츠를 계속 보여준다")
    void malformedTokenOnOptionalAuthPathPassesThroughAsAnonymous() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(OPTIONAL_AUTH_PATH, MALFORMED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        doThrow(new MalformedJwtException("malformed")).when(jwtTokenProvider).validateAndGetClaims(MALFORMED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).hasSize(2);
    }

    @Test
    @DisplayName("인증이 필요한 경로는 인가 계층이 이미 401을 내려주므로 필터가 직접 응답하지 않는다")
    void expiredTokenOnProtectedPathIsLeftToAuthorizationLayer() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(PROTECTED_PATH, EXPIRED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    @Test
    @DisplayName("이름이 같은 accessToken 쿠키가 여러 개 실려 와도 아직 만료되지 않은 토큰을 찾아 인증한다")
    void usableAccessTokenCookieIsFoundAmongDuplicates() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(OPTIONAL_AUTH_PATH, EXPIRED_TOKEN, VALID_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);
        givenTokenBelongsTo(VALID_TOKEN, AUTHENTICATED_USER_ID);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication != null ? authentication.getPrincipal() : null)
                .isEqualTo(AUTHENTICATED_USER_ID);
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
    }

    @Test
    @DisplayName("만료된 accessToken 쿠키는 지우지 않아 나란히 진행된 재발급이 내려준 쿠키를 뒤늦게 삭제하지 않는다")
    void expiredAccessTokenCookieIsKeptSoConcurrentReissueSurvives() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(OPTIONAL_AUTH_PATH, EXPIRED_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsExpired(EXPIRED_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
    }

    @Test
    @DisplayName("토큰을 새로 발급하는 경로는 같은 응답에서 쿠키를 내려주므로 되살릴 수 없는 accessToken 쿠키도 지우지 않는다")
    void rejectedAccessTokenCookieIsKeptOnTokenIssuingPath() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(REFRESH_PATH, LEGACY_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsRejected(LEGACY_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        assertThat(response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        assertThat(filterChain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("되살릴 수 없는 토큰은 남은 Domain 조합까지 쿠키를 지우고 비로그인 사용자로 통과시킨다")
    void rejectedAccessTokenCookieIsClearedAndPassesThroughAsAnonymous() throws ServletException, IOException {
        // given
        MockHttpServletRequest request = requestWithAccessTokenCookies(OPTIONAL_AUTH_PATH, LEGACY_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain filterChain = new MockFilterChain();
        givenTokenIsRejected(LEGACY_TOKEN);

        // when
        jwtAuthenticationFilter.doFilter(request, response, filterChain);

        // then
        List<String> setCookieHeaders = response.getHeaders(HttpHeaders.SET_COOKIE);
        assertThat(setCookieHeaders).hasSize(2);
        assertThat(setCookieHeaders)
                .allMatch(header ->
                        header.startsWith(JwtConstants.ACCESS_TOKEN_COOKIE + "=;") && header.contains("Max-Age=0"));
        assertThat(setCookieHeaders.stream()
                        .filter(header -> header.contains("Domain=" + ACCESS_TOKEN_COOKIE_DOMAIN))
                        .toList())
                .hasSize(1);
        assertThat(setCookieHeaders).noneMatch(header -> header.contains(JwtConstants.REFRESH_TOKEN_COOKIE));
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(filterChain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private MockHttpServletRequest requestWithAccessTokenCookies(String path, String... tokens) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setCookies(Arrays.stream(tokens)
                .map(token -> new Cookie(JwtConstants.ACCESS_TOKEN_COOKIE, token))
                .toArray(Cookie[]::new));
        return request;
    }

    private void givenTokenBelongsTo(String token, UUID userId) {
        doReturn(JwtClaims.builder()
                        .userId(userId)
                        .role(UserRole.USER.getKey())
                        .isPermanent(JwtConstants.EXPIRING_ACCESS_TOKEN_IS_PERMANENT)
                        .build())
                .when(jwtTokenProvider)
                .validateAndGetClaims(token);
    }

    private void givenTokenIsRejected(String token) {
        doThrow(new IllegalArgumentException("허용되지 않는 토큰입니다"))
                .when(jwtTokenProvider)
                .validateAndGetClaims(token);
    }

    private void givenTokenIsExpired(String token) {
        doThrow(new ExpiredJwtException(null, null, "expired"))
                .when(jwtTokenProvider)
                .validateAndGetClaims(token);
    }

    private int customStatusCodeOf(MockHttpServletResponse response) throws IOException {
        return new ObjectMapper()
                .readTree(response.getContentAsString())
                .get("status")
                .asInt();
    }
}
