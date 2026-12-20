package com.techtaurant.mainserver.security.oauth.repository;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URI;
import java.util.Base64;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

/**
 * 쿠키 기반 OAuth2 Authorization Request 저장소.
 * STATELESS 세션 정책에서 OAuth2 플로우가 정상 동작하도록 authorization request를 쿠키에 저장한다.
 * 요청의 Origin/Referer 헤더를 쿠키에 저장하여 인증 완료 후 원래 출처로 리다이렉트할 수 있게 한다.
 */
@Component
@RequiredArgsConstructor
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final Logger logger = LoggerFactory.getLogger(HttpCookieOAuth2AuthorizationRequestRepository.class);

    public static final String OAUTH2_AUTHORIZATION_REQUEST_COOKIE = "oauth2_auth_request";
    public static final String OAUTH2_ORIGIN_COOKIE = "oauth2_origin";
    public static final String OAUTH2_SUCCESS_REDIRECT_URI_COOKIE = "oauth2_success_redirect_uri";
    public static final String OAUTH2_FAILURE_REDIRECT_URI_COOKIE = "oauth2_failure_redirect_uri";
    public static final String SUCCESS_REDIRECT_URI_PARAMETER = "redirect-uri";
    public static final String FAILURE_REDIRECT_URI_PARAMETER = "failure-redirect-uri";
    private static final int COOKIE_EXPIRE_SECONDS = 180;

    private final CookieHelper cookieHelper;

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String authorizationRequestCookie = cookieHelper.getCookie(request, OAUTH2_AUTHORIZATION_REQUEST_COOKIE);
        if (authorizationRequestCookie == null) {
            return null;
        }
        return deserialize(authorizationRequestCookie);
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request, HttpServletResponse response) {
        if (authorizationRequest == null) {
            removeOAuthAuthorizationRequestCookies(response);
            return;
        }

        cookieHelper.addCookie(
                request,
                response,
                OAUTH2_AUTHORIZATION_REQUEST_COOKIE,
                serialize(authorizationRequest),
                COOKIE_EXPIRE_SECONDS);

        // 요청의 Origin을 쿠키에 저장하여 인증 완료 후 원래 출처로 리다이렉트
        String origin = resolveOrigin(request);
        logger.info(
                "saveAuthorizationRequest: resolvedOrigin={}, requestURL={}, queryString={}",
                origin,
                request.getRequestURL(),
                request.getQueryString());
        if (origin != null) {
            cookieHelper.addCookie(request, response, OAUTH2_ORIGIN_COOKIE, origin, COOKIE_EXPIRE_SECONDS);
            logger.info("saveAuthorizationRequest: oauth2_origin cookie set to {}", origin);
        } else {
            logger.warn("saveAuthorizationRequest: origin is null, oauth2_origin cookie NOT set");
        }

        saveRedirectUriCookie(request, response, SUCCESS_REDIRECT_URI_PARAMETER, OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);
        saveRedirectUriCookie(request, response, FAILURE_REDIRECT_URI_PARAMETER, OAUTH2_FAILURE_REDIRECT_URI_COOKIE);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
        removeOAuthAuthorizationRequestCookies(response);
        return authorizationRequest;
    }

    public void removeOAuthAuthorizationRequestCookies(HttpServletResponse response) {
        cookieHelper.deleteCookie(response, OAUTH2_AUTHORIZATION_REQUEST_COOKIE);
        cookieHelper.deleteCookie(response, OAUTH2_ORIGIN_COOKIE);
        cookieHelper.deleteCookie(response, OAUTH2_SUCCESS_REDIRECT_URI_COOKIE);
        cookieHelper.deleteCookie(response, OAUTH2_FAILURE_REDIRECT_URI_COOKIE);
    }

    private void saveRedirectUriCookie(
            HttpServletRequest request, HttpServletResponse response, String parameterName, String cookieName) {
        String redirectUriParameter = request.getParameter(parameterName);
        String redirectUri = redirectUriParameter != null ? UnicodeWhitespace.trim(redirectUriParameter) : null;
        if (redirectUri == null || UnicodeWhitespace.isBlank(redirectUri)) {
            return;
        }

        cookieHelper.addCookie(request, response, cookieName, redirectUri, COOKIE_EXPIRE_SECONDS);
    }

    /**
     * 요청에서 클라이언트 origin을 추출한다.
     * 쿼리 파라미터를 우선 사용하고, 없으면 Origin 헤더, Referer 헤더 순서로 추출한다.
     */
    private String resolveOrigin(HttpServletRequest request) {
        String queryOrigin = request.getParameter("origin");
        if (queryOrigin != null && !UnicodeWhitespace.isBlank(queryOrigin)) {
            return queryOrigin;
        }

        String origin = request.getHeader("Origin");
        if (origin != null && !UnicodeWhitespace.isBlank(origin) && !origin.equals("null")) {
            return origin;
        }

        String referer = request.getHeader("Referer");
        if (referer != null && !UnicodeWhitespace.isBlank(referer)) {
            try {
                URI uri = new URI(referer);
                String port =
                        uri.getPort() != -1 && uri.getPort() != 80 && uri.getPort() != 443 ? ":" + uri.getPort() : "";
                return uri.getScheme() + "://" + uri.getHost() + port;
            } catch (Exception e) {
                logger.warn("Failed to parse Referer header: {}", referer);
                return null;
            }
        }

        return null;
    }

    @SneakyThrows(IOException.class)
    private String serialize(OAuth2AuthorizationRequest authorizationRequest) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            try (ObjectOutputStream oos = new ObjectOutputStream(baos)) {
                oos.writeObject(authorizationRequest);
            }
            return Base64.getUrlEncoder().encodeToString(baos.toByteArray());
        }
    }

    private OAuth2AuthorizationRequest deserialize(String cookie) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(cookie);
            try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes)) {
                try (ObjectInputStream ois = new ObjectInputStream(bais)) {
                    return Objects.requireNonNull((OAuth2AuthorizationRequest) ois.readObject());
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to deserialize OAuth2 authorization request: {}", e.getMessage());
            return null;
        }
    }
}
