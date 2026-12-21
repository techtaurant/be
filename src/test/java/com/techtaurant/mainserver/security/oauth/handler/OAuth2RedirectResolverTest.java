package com.techtaurant.mainserver.security.oauth.handler;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.security.config.CorsProperties;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.oauth.repository.HttpCookieOAuth2AuthorizationRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class OAuth2RedirectResolverTest {
    private final CookieHelper cookieHelper = strictMock(CookieHelper.class);
    private OAuth2RedirectResolver resolver;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        resolver = new OAuth2RedirectResolver(
                cookieHelper,
                CorsProperties.builder()
                        .allowedOriginPatterns(
                                "https://techtaurant.com,https://*.techtaurant.com,http://localhost:3000")
                        .build());
        request = new MockHttpServletRequest();
    }

    @Test
    @DisplayName("성공 redirect-uri가 내부 path이면 허용된 origin과 결합한다")
    void resolve_success_redirect_with_internal_path() {
        // given
        doReturn("https://techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("/ko/oauth/callback?redirect=%2Fko%2Fpost%2Fwrite")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://techtaurant.com/ko/oauth/callback?redirect=%2Fko%2Fpost%2Fwrite");
    }

    @Test
    @DisplayName("실패 redirect-uri가 허용된 absolute URL이면 그대로 사용한다")
    void resolve_failure_redirect_with_allowed_absolute_url() {
        // given
        doReturn("https://techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("http://localhost:3000/ko/oauth/error")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveFailureRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("http://localhost:3000/ko/oauth/error");
    }

    @Test
    @DisplayName("origin 쿠키가 허용된 서브도메인 패턴과 일치하면 내부 path와 결합한다")
    void resolve_redirect_with_origin_matching_allowed_pattern() {
        // given
        doReturn("https://preview.techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("/ko/oauth/callback")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://preview.techtaurant.com/ko/oauth/callback");
    }

    @Test
    @DisplayName("redirect-uri absolute URL이 허용된 서브도메인 패턴과 일치하면 그대로 사용한다")
    void resolve_absolute_redirect_matching_allowed_pattern() {
        // given
        doReturn("https://techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("https://preview.techtaurant.com/ko/oauth/error")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveFailureRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://preview.techtaurant.com/ko/oauth/error");
    }

    @Test
    @DisplayName("redirect-uri absolute URL의 origin이 허용되지 않으면 기본 실패 경로로 fallback한다")
    void fallback_failure_redirect_when_absolute_url_origin_is_not_allowed() {
        // given
        doReturn("https://techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("https://evil.example/ko/oauth/error")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveFailureRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://techtaurant.com/oauth/error");
    }

    @Test
    @DisplayName("origin 쿠키가 허용되지 않으면 첫 번째 허용 origin으로 내부 path를 결합한다")
    void fallback_origin_when_origin_cookie_is_not_allowed() {
        // given
        doReturn("https://evil.example")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("/en/oauth/callback")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://techtaurant.com/en/oauth/callback");
    }

    @Test
    @DisplayName("첫 허용 패턴이 wildcard이면 첫 구체 origin으로 fallback한다")
    void fallback_to_first_concrete_origin_when_wildcard_pattern_is_first() {
        // given
        resolver = new OAuth2RedirectResolver(
                cookieHelper,
                CorsProperties.builder()
                        .allowedOriginPatterns("https://*.techtaurant.com,https://techtaurant.com")
                        .build());
        doReturn("https://evil.example")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("/en/oauth/callback")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://techtaurant.com/en/oauth/callback");
    }

    @Test
    @DisplayName("성공 redirect-uri가 없으면 기본 성공 경로로 fallback한다")
    void fallback_success_redirect_when_redirect_uri_is_missing() {
        // given
        doReturn("https://techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn(null)
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://techtaurant.com/oauth/callback");
    }

    @Test
    @DisplayName("origin이 wildcard 허용 패턴과 일치하면 실제 origin으로 redirect한다")
    void resolve_actual_origin_matching_wildcard_pattern() {
        // given
        resolver = resolverWithAllowedOrigins("https://*.techtaurant.com");
        doReturn("https://dev.techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn(null)
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://dev.techtaurant.com/oauth/callback");
    }

    @Test
    @DisplayName("허용되지 않은 origin은 wildcard가 아닌 안전한 기본 origin으로 fallback한다")
    void fallback_safely_without_using_wildcard_as_origin() {
        // given
        resolver = resolverWithAllowedOrigins("https://*.techtaurant.com");
        doReturn("https://evil.example")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn(null)
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("http://localhost:3000/oauth/callback");
    }

    @Test
    @DisplayName("내부 path는 wildcard와 일치한 실제 origin과 결합한다")
    void resolve_internal_path_with_actual_origin_matching_wildcard_pattern() {
        // given
        resolver = resolverWithAllowedOrigins("https://*.techtaurant.com");
        doReturn("https://dev.techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("/posts")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveSuccessRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://dev.techtaurant.com/posts");
    }

    @Test
    @DisplayName("absolute redirect URL의 origin이 wildcard 패턴과 일치하면 그대로 사용한다")
    void resolve_absolute_redirect_url_matching_wildcard_pattern() {
        // given
        resolver = resolverWithAllowedOrigins("https://*.techtaurant.com");
        doReturn("https://dev.techtaurant.com")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        doReturn("https://dev.techtaurant.com/oauth/error")
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE);

        // when
        String redirectUrl = resolver.resolveFailureRedirectUrl(request);

        // then
        assertThat(redirectUrl).isEqualTo("https://dev.techtaurant.com/oauth/error");
    }

    private OAuth2RedirectResolver resolverWithAllowedOrigins(String allowedOrigins) {
        return new OAuth2RedirectResolver(
                cookieHelper,
                CorsProperties.builder().allowedOriginPatterns(allowedOrigins).build());
    }
}
