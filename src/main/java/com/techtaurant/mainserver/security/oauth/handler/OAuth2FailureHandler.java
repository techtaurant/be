package com.techtaurant.mainserver.security.oauth.handler;

import com.techtaurant.mainserver.common.status.StatusMessageResolver;
import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.security.oauth.repository.HttpCookieOAuth2AuthorizationRequestRepository;
import com.techtaurant.mainserver.security.oauth.status.OAuthStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

@Component
@RequiredArgsConstructor
public class OAuth2FailureHandler implements AuthenticationFailureHandler {
    private static final Logger logger = LoggerFactory.getLogger(OAuth2FailureHandler.class);

    private final HttpCookieOAuth2AuthorizationRequestRepository cookieOAuth2AuthorizationRequestRepository;
    private final OAuth2RedirectResolver redirectResolver;
    private final StatusMessageResolver statusMessageResolver;

    @Override
    public void onAuthenticationFailure(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        String clientIp =
                forwardedFor != null ? UnicodeWhitespace.trim(forwardedFor.split(",", -1)[0]) : request.getRemoteAddr();
        String oauthProvider = extractOAuthProvider(request.getRequestURI());

        logger.error(
                "OAuth2 authentication failed: provider={}, error={}, errorClass={}, clientIp={}",
                oauthProvider,
                exception.getMessage(),
                exception.getClass().getSimpleName(),
                clientIp,
                exception);

        OAuthStatus status = OAuthStatus.OAUTH_AUTHENTICATION_FAILED;
        String baseUrl = redirectResolver.resolveFailureRedirectUrl(request);

        String redirectUrl = UriComponentsBuilder.fromUriString(baseUrl)
                .queryParam("error", status.getCustomStatusCode())
                .queryParam("message", statusMessageResolver.resolve(status, request))
                .build()
                .encode()
                .toUriString();

        cookieOAuth2AuthorizationRequestRepository.removeOAuthAuthorizationRequestCookies(response);

        response.sendRedirect(redirectUrl);
    }

    /**
     * Request URI에서 OAuth provider 이름을 추출한다.
     * 예: /login/oauth2/code/google -> google
     */
    private String extractOAuthProvider(String requestUri) {
        String[] segments = requestUri.split("/", -1);
        for (int index = segments.length - 1; index >= 0; index--) {
            if (!UnicodeWhitespace.isBlank(segments[index])) {
                return segments[index];
            }
        }
        return "unknown";
    }
}
