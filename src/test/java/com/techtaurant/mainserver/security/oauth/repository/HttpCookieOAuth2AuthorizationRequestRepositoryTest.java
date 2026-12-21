package com.techtaurant.mainserver.security.oauth.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.security.helper.CookieHelper;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

class HttpCookieOAuth2AuthorizationRequestRepositoryTest {
    private final CookieHelper cookieHelper = mock(CookieHelper.class);
    private final HttpCookieOAuth2AuthorizationRequestRepository repository =
            new HttpCookieOAuth2AuthorizationRequestRepository(cookieHelper);

    @Test
    @DisplayName("OAuth 시작 요청의 성공/실패 redirect-uri를 쿠키에 저장한다")
    void save_success_and_failure_redirect_uri_cookies() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("origin", "https://techtaurant.com");
        request.addParameter("redirect-uri", "/ko/oauth/callback?redirect=%2Fko%2Fpost%2Fwrite");
        request.addParameter("failure-redirect-uri", "/ko/oauth/error");
        MockHttpServletResponse response = new MockHttpServletResponse();
        OAuth2AuthorizationRequest authorizationRequest = createAuthorizationRequest();

        doNothing().when(cookieHelper).addCookie(any(), any(), any(), any(), anyInt());

        // when
        repository.saveAuthorizationRequest(authorizationRequest, request, response);

        // then
        verify(cookieHelper, atLeastOnce())
                .addCookie(
                        eq(request),
                        eq(response),
                        eq(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE),
                        eq("/ko/oauth/callback?redirect=%2Fko%2Fpost%2Fwrite"),
                        anyInt());
        verify(cookieHelper, atLeastOnce())
                .addCookie(
                        eq(request),
                        eq(response),
                        eq(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE),
                        eq("/ko/oauth/error"),
                        anyInt());
    }

    @Test
    @DisplayName("OAuth authorization request 쿠키를 지울 때 redirect-uri 쿠키도 함께 지운다")
    void remove_redirect_uri_cookies() {
        // given
        MockHttpServletResponse response = new MockHttpServletResponse();

        doNothing().when(cookieHelper).deleteCookie(any(), any());

        // when
        repository.removeOAuthAuthorizationRequestCookies(response);

        // then
        verify(cookieHelper, atLeastOnce())
                .deleteCookie(
                        response, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);
        verify(cookieHelper, atLeastOnce())
                .deleteCookie(
                        response, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE);
    }

    @Test
    @DisplayName("콜백에서 authorization request를 꺼낼 때 OAuth 쿠키 네 개를 함께 지운다")
    void remove_authorization_request_clears_cookies() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        OAuth2AuthorizationRequest authorizationRequest = createAuthorizationRequest();
        doReturn(serializeToCookieValue(authorizationRequest))
                .when(cookieHelper)
                .getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE);

        // when
        OAuth2AuthorizationRequest loaded = repository.removeAuthorizationRequest(request, response);

        // then
        assertThat(loaded != null ? loaded.getState() : null).isEqualTo(authorizationRequest.getState());
        for (String cookieName : List.of(
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE,
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE,
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE,
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE)) {
            verify(cookieHelper, atLeastOnce()).deleteCookie(response, cookieName);
        }
    }

    /**
     * 저장소가 쿠키에 실제로 싣는 형식으로 만들어야 읽기 경로가 그대로 검증된다.
     */
    private String serializeToCookieValue(OAuth2AuthorizationRequest authorizationRequest) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        ArgumentCaptor<String> savedValues = ArgumentCaptor.forClass(String.class);
        doNothing()
                .when(cookieHelper)
                .addCookie(
                        any(),
                        any(),
                        eq(HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_AUTHORIZATION_REQUEST_COOKIE),
                        savedValues.capture(),
                        anyInt());
        repository.saveAuthorizationRequest(authorizationRequest, request, response);

        List<String> capturedValues = savedValues.getAllValues();
        if (capturedValues.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (capturedValues.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return capturedValues.get(0);
    }

    private OAuth2AuthorizationRequest createAuthorizationRequest() {
        return OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("client-id")
                .redirectUri("https://api.techtaurant.com/login/oauth2/code/google")
                .state("state")
                .build();
    }
}
